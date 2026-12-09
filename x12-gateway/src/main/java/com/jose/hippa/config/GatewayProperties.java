// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the X12 gateway ({@code gateway.*} in application.yml). Secrets come from the environment or
 * from {@code config/secrets.yml} (git-ignored), never from the committed files.
 */
@ConfigurationProperties(prefix = "gateway")
public class GatewayProperties {

    private final Fhir fhir = new Fhir();
    private final Oauth oauth = new Oauth();
    private final Partners partners = new Partners();

    public Fhir getFhir() {
        return fhir;
    }

    public Oauth getOauth() {
        return oauth;
    }

    public Partners getPartners() {
        return partners;
    }

    public static class Fhir {
        /** FHIR server base, e.g. http://localhost:8080/fhir */
        private String baseUrl = "http://localhost:8080/fhir";
        private int timeoutSeconds = 20;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }

    public static class Oauth {
        /** Keycloak token endpoint of the platform realm. */
        private String tokenUrl = "http://localhost:8180/realms/fhir/protocol/openid-connect/token";
        /** Confidential client of the gateway: service account for FHIR calls, direct grant to check partners. */
        private String clientId = "x12-gateway";
        private String clientSecret;
        /** SMART scopes requested for the gateway's own FHIR calls. */
        private String scope = "system/*.cruds";

        public String getTokenUrl() {
            return tokenUrl;
        }

        public void setTokenUrl(String tokenUrl) {
            this.tokenUrl = tokenUrl;
        }

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        /** A rotated secret from the platform folder wins over the configured one (see PlatformSecretsReader). */
        private java.util.function.Supplier<String> clientSecretSupplier;

        public String getClientSecret() {
            String rotated = clientSecretSupplier == null ? null : clientSecretSupplier.get();
            return rotated != null && !rotated.isBlank() ? rotated : clientSecret;
        }

        public void setClientSecretSupplier(java.util.function.Supplier<String> clientSecretSupplier) {
            this.clientSecretSupplier = clientSecretSupplier;
        }

        public void setClientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
        }

        public String getScope() {
            return scope;
        }

        public void setScope(String scope) {
            this.scope = scope;
        }
    }

    public static class Partners {
        /** Keycloak realm role a trading partner account must have. */
        private String role = "x12-partner";
        /** How long a successful partner sign-in is remembered (seconds). */
        private int cacheSeconds = 300;

        public String getRole() {
            return role;
        }

        public void setRole(String role) {
            this.role = role;
        }

        public int getCacheSeconds() {
            return cacheSeconds;
        }

        public void setCacheSeconds(int cacheSeconds) {
            this.cacheSeconds = cacheSeconds;
        }
    }
}
