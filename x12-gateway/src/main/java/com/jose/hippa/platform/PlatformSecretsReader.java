// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.jose.hippa.config.GatewayProperties;

import jakarta.annotation.PostConstruct;

/**
 * Live secrets from the platform folder (secrets.json), re-read when the file changes. The gateway's Keycloak
 * client secret ({@code keycloak.client.x12-gateway}) is taken from here when an administrator has rotated it on the
 * portal, so a rotation needs no restart; otherwise the configured gateway.oauth.client-secret is used.
 */
@Component
public class PlatformSecretsReader {

    public static final String GATEWAY_CLIENT_SECRET = "keycloak.client.x12-gateway";

    private static final Logger log = LoggerFactory.getLogger(PlatformSecretsReader.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Path root;
    private final GatewayProperties props;
    private JsonNode secrets = MissingNode.getInstance();
    private long stamp = -1;
    private PlatformSecrets box;

    public PlatformSecretsReader(@Value("${platform.home:}") String home, GatewayProperties props) {
        this.root = home == null || home.isBlank() ? null : Path.of(home);
        this.props = props;
    }

    @PostConstruct
    void wire() {
        if (root != null) {
            props.getOauth().setClientSecretSupplier(() -> secret(GATEWAY_CLIENT_SECRET));
        }
    }

    /** A decrypted secret, or null when it is not set (or cannot be read: logged). */
    public synchronized String secret(String name) {
        if (root == null) {
            return null;
        }
        Path f = root.resolve("secrets.json");
        try {
            if (!Files.isRegularFile(f)) {
                return null;
            }
            long now = Files.getLastModifiedTime(f).toMillis() ^ Files.size(f);
            if (now != stamp) {
                secrets = JSON.readTree(f.toFile());
                stamp = now;
            }
            JsonNode sealed = secrets.path("values").path(name);
            if (sealed.isMissingNode()) {
                return null;
            }
            if (box == null) {
                box = PlatformSecrets.fromKeyFile(Files.readString(root.resolve("platform.key")));
            }
            return box.decrypt(name, sealed);
        } catch (IOException | RuntimeException e) {
            log.error("Platform secret {} cannot be read: {}", name, e.getMessage());
            return null;
        }
    }
}
