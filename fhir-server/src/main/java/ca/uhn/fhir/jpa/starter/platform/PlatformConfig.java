// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.catalina.connector.Connector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * With TLS on (see {@link PlatformEnvironment}): a second, plain HTTP connector on the internal port, bound to
 * 127.0.0.1 only, for the portal and the X12 gateway on this server. And for every start: status/fhir-server.json
 * in the platform folder, so the Administration page can show which settings revision this server runs with.
 */
@Configuration
public class PlatformConfig {

	private static final Logger ourLog = LoggerFactory.getLogger(PlatformConfig.class);

	@Bean
	@ConditionalOnProperty(name = "platform.tls-active", havingValue = "true")
	public WebServerFactoryCustomizer<TomcatServletWebServerFactory> platformInternalConnector(Environment env) {
		int internal = env.getProperty("platform.internal-port", Integer.class, 8080);
		return factory -> {
			Connector http = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
			http.setPort(internal);
			http.setProperty("address", "127.0.0.1");
			factory.addAdditionalTomcatConnectors(http);
			ourLog.info("Internal HTTP for this server only: http://127.0.0.1:{}", internal);
		};
	}

	/** Live view of the platform folder (empty when platform.home is not set). */
	@Bean
	public PlatformFolder platformFolder(Environment env) {
		return new PlatformFolder(env.getProperty("platform.home"));
	}

	@Bean
	public PlatformOperationsProvider platformOperationsProvider(PlatformFolder folder) {
		return new PlatformOperationsProvider(folder);
	}

	@EventListener(ApplicationReadyEvent.class)
	public void writeStatus(ApplicationReadyEvent event) {
		Environment env = event.getApplicationContext().getEnvironment();
		String home = env.getProperty("platform.home");
		if (home == null || home.isBlank()) {
			return;
		}
		Map<String, Object> status = new LinkedHashMap<>();
		status.put("app", PlatformEnvironment.APP_NAME);
		status.put("startedAt", Instant.now().toString());
		status.put("settingsRevision", Integer.parseInt(env.getProperty("platform.settings-revision", "0")));
		status.put("tls", Boolean.parseBoolean(env.getProperty("platform.tls-active", "false")));
		status.put("platformCertificate", Boolean.parseBoolean(env.getProperty("platform.tls-active", "false")));
		status.put("port", env.getProperty("local.server.port", env.getProperty("server.port", "")));
		status.put("internalPort", env.getProperty("platform.internal-port", ""));
		status.put("pid", ProcessHandle.current().pid());
		try {
			Path dir = Path.of(home, "status");
			Files.createDirectories(dir);
			Path tmp = dir.resolve(PlatformEnvironment.APP_NAME + ".json.tmp");
			new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), status);
			Files.move(tmp, dir.resolve(PlatformEnvironment.APP_NAME + ".json"),
					java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			ourLog.warn("Could not write the platform status file: {}", e.getMessage());
		}
	}
}
