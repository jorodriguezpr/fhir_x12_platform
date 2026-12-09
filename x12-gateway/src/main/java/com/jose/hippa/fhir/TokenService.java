// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.fhir;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jose.hippa.config.GatewayProperties;

/**
 * Tokens from the platform's Keycloak realm:
 * <ul>
 *   <li>{@link #systemToken()}: the gateway's own access token (client credentials of {@code x12-gateway}),
 *       used for every FHIR call;</li>
 *   <li>{@link #isPartner(String, String)}: checks a trading partner's WS-Security user name and password
 *       (Keycloak direct grant) and that the account has the partner role. Partner accounts live in Keycloak
 *       like every other user of the platform.</li>
 * </ul>
 */
@Service
public class TokenService {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    private final GatewayProperties.Oauth oauth;
    private final GatewayProperties.Partners partners;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, Instant> partnerCache = new ConcurrentHashMap<>();

    private volatile String token;
    private volatile Instant tokenExpires = Instant.EPOCH;

    public TokenService(GatewayProperties properties) {
        this.oauth = properties.getOauth();
        this.partners = properties.getPartners();
    }

    /** A valid access token for the gateway's FHIR calls (renewed 30 seconds before it expires). */
    public synchronized String systemToken() {
        if (token != null && Instant.now().isBefore(tokenExpires.minusSeconds(30))) {
            return token;
        }
        if (oauth.getClientSecret() == null || oauth.getClientSecret().isBlank()) {
            throw new IllegalStateException("gateway.oauth.client-secret is not set");
        }
        JsonNode body = post(Map.of("grant_type", "client_credentials", "client_id", oauth.getClientId(),
                "client_secret", oauth.getClientSecret(), "scope", oauth.getScope()));
        if (body == null || !body.hasNonNull("access_token")) {
            throw new IllegalStateException("The gateway could not get an access token from Keycloak");
        }
        token = body.get("access_token").asText();
        tokenExpires = Instant.now().plusSeconds(body.path("expires_in").asLong(60));
        return token;
    }

    /** True when the user name and password belong to an enabled Keycloak user with the partner role. */
    public boolean isPartner(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return false;
        }
        String key = digest(username + "\u0000" + password);
        Instant until = partnerCache.get(key);
        if (until != null && Instant.now().isBefore(until)) {
            return true;
        }
        JsonNode body = post(Map.of("grant_type", "password", "client_id", oauth.getClientId(),
                "client_secret", oauth.getClientSecret() == null ? "" : oauth.getClientSecret(),
                "username", username, "password", password, "scope", "openid"));
        boolean ok = body != null && body.hasNonNull("access_token") && hasRole(body.get("access_token").asText());
        if (ok) {
            partnerCache.put(key, Instant.now().plusSeconds(partners.getCacheSeconds()));
        }
        return ok;
    }

    private boolean hasRole(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
            for (JsonNode role : claims.path("realm_access").path("roles")) {
                if (partners.getRole().equals(role.asText())) {
                    return true;
                }
            }
        } catch (IOException | RuntimeException e) {
            log.warn("Unreadable partner token");
        }
        return false;
    }

    /** POSTs a form to the token endpoint; null on a 4xx answer (wrong credentials), exception on other failures. */
    private JsonNode post(Map<String, String> form) {
        String encoded = form.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(oauth.getTokenUrl()))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(encoded)).build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400 && response.statusCode() < 500) {
                return null;
            }
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Keycloak answered " + response.statusCode());
            }
            return json.readTree(response.body());
        } catch (IOException e) {
            throw new IllegalStateException("Keycloak is not reachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling Keycloak", e);
        }
    }

    private static String digest(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
