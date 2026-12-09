// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.platform;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Writes status/x12-gateway.json in the platform folder when the gateway has started (settings revision, TLS). */
@Component
public class PlatformStatus {

    private static final Logger log = LoggerFactory.getLogger(PlatformStatus.class);

    @EventListener(ApplicationReadyEvent.class)
    public void write(ApplicationReadyEvent event) {
        Environment env = event.getApplicationContext().getEnvironment();
        String home = env.getProperty("platform.home");
        if (home == null || home.isBlank()) {
            return;
        }
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("app", PlatformEnvironment.APP_NAME);
        status.put("startedAt", Instant.now().toString());
        status.put("settingsRevision", Integer.parseInt(env.getProperty("platform.settings-revision", "0")));
        // the gateway always serves HTTPS; platformCertificate = with the platform certificate, not its own keystore
        status.put("tls", Boolean.parseBoolean(env.getProperty("server.ssl.enabled", "true")));
        status.put("platformCertificate", Boolean.parseBoolean(env.getProperty("platform.tls-active", "false")));
        status.put("port", env.getProperty("local.server.port", env.getProperty("server.port", "")));
        status.put("pid", ProcessHandle.current().pid());
        try {
            Path dir = Path.of(home, "status");
            Files.createDirectories(dir);
            Path tmp = dir.resolve(PlatformEnvironment.APP_NAME + ".json.tmp");
            new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), status);
            Files.move(tmp, dir.resolve(PlatformEnvironment.APP_NAME + ".json"), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            log.warn("Could not write the platform status file: {}", e.getMessage());
        }
    }
}
