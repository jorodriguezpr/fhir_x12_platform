// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.platform;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.commons.logging.Log;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Applies the shared platform settings (settings.json in {@code platform.home} / PLATFORM_HOME, maintained on the
 * portal's Administration pages) to the gateway before anything else is configured:
 * <ul>
 *   <li>the FHIR server and Keycloak token endpoint over their internal addresses on this server</li>
 *   <li>the HTTPS port of the public gateway address</li>
 *   <li>TLS on: the platform certificate (certs/current, reloaded when it is replaced) instead of
 *       config/gateway-keystore.p12</li>
 * </ul>
 * Without a platform folder nothing changes. Same rules as the FHIR server's PlatformEnvironment.
 */
public class PlatformEnvironment implements EnvironmentPostProcessor, Ordered {

    public static final String SOURCE_NAME = "platformSettings";
    public static final String APP_NAME = "x12-gateway";

    private final Log log;

    public PlatformEnvironment(DeferredLogFactory logs) {
        this.log = logs.getLog(PlatformEnvironment.class);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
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
            log.info("Platform folder " + root + " has no settings.json yet; using the gateway's own configuration");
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
            log.info("Platform settings revision " + props.get("platform.settings-revision") + " applied from " + root);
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

        String internalFhir = trimSlash(s.path("internal").path("fhirServer").asText(""));
        String internalKeycloak = trimSlash(s.path("internal").path("keycloak").asText(""));
        if (!internalFhir.isEmpty()) {
            p.put("gateway.fhir.base-url", internalFhir);
        }
        if (!internalKeycloak.isEmpty()) {
            p.put("gateway.oauth.token-url", internalKeycloak + "/realms/" + realm + "/protocol/openid-connect/token");
        }
        String gateway = s.path("addresses").path("gateway").asText("");
        if (!gateway.isEmpty()) {
            p.put("server.port", String.valueOf(port(gateway, 8443)));
        }

        boolean tls = s.path("tls").path("enabled").asBoolean(false);
        Path cert = root.resolve("certs/current/fullchain.pem");
        Path key = root.resolve("certs/current/privkey.pem");
        if (tls && Files.isRegularFile(cert) && Files.isRegularFile(key)) {
            // the bundle replaces the gateway's own keystore (Spring refuses both at once)
            p.put("server.ssl.enabled", "true");
            p.put("server.ssl.key-store", "");
            p.put("server.ssl.key-store-type", "");
            p.put("server.ssl.key-store-password", "");
            p.put("server.ssl.bundle", "platform");
            p.put("spring.ssl.bundle.pem.platform.keystore.certificate", cert.toUri().toString());
            p.put("spring.ssl.bundle.pem.platform.keystore.private-key", key.toUri().toString());
            p.put("spring.ssl.bundle.pem.platform.reload-on-update", "true");
            p.put("platform.tls-active", "true");
        } else {
            if (tls) {
                log.warn("TLS is on in the platform settings but no certificate is installed in "
                        + root.resolve("certs/current") + "; the gateway keeps its own keystore");
            }
            p.put("platform.tls-active", "false");
        }
        return p;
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
