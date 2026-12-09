// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.logging.Log;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Applies the shared platform settings (settings.json in {@code platform.home} / PLATFORM_HOME, maintained on the
 * portal's Administration pages) to this server's configuration, before anything else is configured:
 * <ul>
 *   <li>SMART issuer = the public Keycloak address (also published); this server fetches the signing keys over the internal address</li>
 *   <li>CORS origins</li>
 *   <li>TLS on: HTTPS on the port of the public FHIR address, with the platform certificate
 *       (certs/current, reloaded when it is replaced), plus plain HTTP on the internal port for 127.0.0.1 only</li>
 * </ul>
 * Without a platform folder nothing changes. The settings rank below environment variables and command-line
 * arguments but above application.yaml and config/secrets.yaml.
 */
public class PlatformEnvironment implements EnvironmentPostProcessor, Ordered {

	public static final String SOURCE_NAME = "platformSettings";
	public static final String APP_NAME = "fhir-server";

	private final Log log;

	public PlatformEnvironment(DeferredLogFactory logs) {
		this.log = logs.getLog(PlatformEnvironment.class);
	}

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE; // after config files are loaded (platform.home may come from secrets.yaml)
	}

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
		String home = env.getProperty("platform.home");
		if (home == null || home.isBlank()) {
			return;
		}
		Path root = Path.of(home);
		Path file = root.resolve("settings.json");
		if (!Files.isRegularFile(file)) {
			log.info("Platform folder " + root + " has no settings.json yet; using this server's own configuration");
			return;
		}
		try {
			Map<String, Object> props = properties(new ObjectMapper().readTree(file.toFile()), root, log);
			MapPropertySource source = new MapPropertySource(SOURCE_NAME, props);
			if (env.getPropertySources().contains(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)) {
				env.getPropertySources().addAfter(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, source);
			} else {
				env.getPropertySources().addFirst(source);
			}
			log.info("Platform settings revision " + props.get("platform.settings-revision") + " applied from " + root
					+ ("true".equals(props.get("platform.tls-active")) ? " (HTTPS on port " + props.get("server.port") + ")" : ""));
		} catch (IOException | RuntimeException e) {
			throw new IllegalStateException("The platform settings " + file + " cannot be read: " + e.getMessage(), e);
		}
	}

	/** The Spring properties for these settings. Package-private for tests. */
	static Map<String, Object> properties(JsonNode s, Path root, Log log) {
		Map<String, Object> p = new LinkedHashMap<>();
		String realm = s.path("realm").asText("fhir");
		p.put("platform.home", root.toString());
		p.put("platform.settings-revision", s.path("revision").asText("0"));

		String keycloak = trimSlash(s.path("addresses").path("keycloak").asText(""));
		String internalKeycloak = trimSlash(s.path("internal").path("keycloak").asText(""));
		if (!keycloak.isEmpty()) {
			p.put("smart.issuer", keycloak + "/realms/" + realm);
		}
		if (!internalKeycloak.isEmpty()) {
			p.put("smart.jwks-fetch-uri", internalKeycloak + "/realms/" + realm + "/protocol/openid-connect/certs");
		}

		JsonNode origins = s.path("cors").path("allowedOrigins");
		if (origins.isArray() && !origins.isEmpty()) {
			for (int i = 0; i < origins.size(); i++) {
				p.put("hapi.fhir.cors.allowed_origin[" + i + "]", origins.get(i).asText());
			}
		}

		connection(s.path("connections").path("fhirDatabase"), "spring.datasource", "db.fhir.password", root, p, log);
		connection(s.path("connections").path("payerDatabase"), "payer.source", "db.payer.password", root, p, log);

		boolean tls = s.path("tls").path("enabled").asBoolean(false);
		Path cert = root.resolve("certs/current/fullchain.pem");
		Path key = root.resolve("certs/current/privkey.pem");
		if (tls && Files.isRegularFile(cert) && Files.isRegularFile(key)) {
			p.put("server.port", String.valueOf(port(s.path("addresses").path("fhirServer").asText(""), 443)));
			p.put("server.ssl.bundle", "platform");
			p.put("spring.ssl.bundle.pem.platform.keystore.certificate", cert.toUri().toString());
			p.put("spring.ssl.bundle.pem.platform.keystore.private-key", key.toUri().toString());
			p.put("spring.ssl.bundle.pem.platform.reload-on-update", "true");
			p.put("platform.tls-active", "true");
			p.put("platform.internal-port", String.valueOf(port(s.path("internal").path("fhirServer").asText(""), 8080)));
		} else {
			if (tls) {
				log.warn("TLS is on in the platform settings but no certificate is installed in " + root.resolve("certs/current")
						+ "; this server stays on plain HTTP until one is installed and it is restarted");
			}
			p.put("platform.tls-active", "false");
		}
		return p;
	}

	/**
	 * A SQL Server connection managed on Administration → Connections. When its password cannot be decrypted the
	 * connection is NOT overridden (the configuration files stay in charge) and the problem is logged.
	 */
	private static void connection(JsonNode c, String prefix, String secretName, Path root, Map<String, Object> p, Log log) {
		if (c.isMissingNode() || c.isNull()) {
			return;
		}
		String password;
		try {
			password = new PlatformFolder(root.toString()).secret(secretName);
		} catch (RuntimeException e) {
			log.error("Platform connection " + prefix + " not applied: its password cannot be read (" + e.getMessage() + ")");
			return;
		}
		if (password == null) {
			log.error("Platform connection " + prefix + " not applied: no password is set for it");
			return;
		}
		p.put(prefix + ".url", PlatformFolder.sqlServerUrl(c));
		p.put(prefix + ".username", c.path("username").asText(""));
		p.put(prefix + ".password", password);
	}

	static int port(String url, int fallback) {
		try {
			URI u = URI.create(url);
			if (u.getPort() > 0) {
				return u.getPort();
			}
			return "https".equalsIgnoreCase(u.getScheme()) ? 443 : "http".equalsIgnoreCase(u.getScheme()) ? 80 : fallback;
		} catch (IllegalArgumentException e) {
			return fallback;
		}
	}

	private static String trimSlash(String s) {
		return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
	}
}
