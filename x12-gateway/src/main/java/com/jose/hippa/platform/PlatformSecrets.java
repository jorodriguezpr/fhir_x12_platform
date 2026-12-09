// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.platform;

import com.fasterxml.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decrypts a secret of the platform folder (secrets.json), written by the portal's SecretBox:
 * AES-256-GCM, 12-byte nonce, 16-byte tag appended to the ciphertext, the secret's name as additional
 * authenticated data. {@code {"v": 1, "iv": base64, "data": base64(ciphertext || tag)}}.
 */
public final class PlatformSecrets {

    private final byte[] key;

    public PlatformSecrets(byte[] key) {
        if (key.length != 32) {
            throw new IllegalArgumentException("The platform key must be 32 bytes");
        }
        this.key = key.clone();
    }

    public static PlatformSecrets fromKeyFile(String base64) {
        return new PlatformSecrets(Base64.getDecoder().decode(base64.trim()));
    }

    public String decrypt(String name, JsonNode box) {
        if (box == null || box.path("v").asInt() != 1) {
            throw new IllegalArgumentException("The secret " + name + " is not in a known format");
        }
        try {
            byte[] iv = Base64.getDecoder().decode(box.path("iv").asText());
            byte[] data = Base64.getDecoder().decode(box.path("data").asText());
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            return new String(c.doFinal(data), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("The secret " + name + " cannot be decrypted (wrong platform key?)", e);
        }
    }
}
