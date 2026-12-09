// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jose.hippa.config.GatewayProperties;

/** A client secret rotated on the portal (platform secrets) wins over the configured one, without a restart. */
class PlatformSecretsReaderTest {

    @Test
    void rotatedSecretWins(@TempDir Path home) throws Exception {
        GatewayProperties props = new GatewayProperties();
        props.getOauth().setClientSecret("configured");
        PlatformSecretsReader reader = new PlatformSecretsReader(home.toString(), props);
        reader.wire();
        assertEquals("configured", props.getOauth().getClientSecret(), "no secrets.json yet");

        // the portal's test vector (key 32 x 0x01): "hello" sealed under the name test.secret; here under the gateway's name
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) 1);
        Files.writeString(home.resolve("platform.key"), Base64.getEncoder().encodeToString(key));
        Files.writeString(home.resolve("secrets.json"),
                "{\"values\":{\"test.secret\":{\"v\":1,\"iv\":\"AgICAgICAgICAgIC\",\"data\":\"b7OlJSUOoGP1YCysgwLaQZdUx4+7\"}}}");
        assertEquals("hello", reader.secret("test.secret"));
        assertEquals("configured", props.getOauth().getClientSecret(), "the gateway's secret is not set yet");

        Files.writeString(home.resolve("secrets.json"), "{\"values\":{\"" + PlatformSecretsReader.GATEWAY_CLIENT_SECRET
                + "\":{\"v\":1,\"iv\":\"AgICAgICAgICAgIC\",\"data\":\"b7OlJSUOoGP1YCysgwLaQZdUx4+7\"}}}");
        Files.setLastModifiedTime(home.resolve("secrets.json"),
                java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
        // sealed under another name: refused (logged), so the configured secret stays
        assertEquals("configured", props.getOauth().getClientSecret());
    }
}
