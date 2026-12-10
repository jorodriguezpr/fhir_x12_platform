// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SMART on FHIR / OAuth2 settings ({@code smart.*} in application.yaml).
 *
 * <p>The FHIR server is an OAuth2 resource server: it does not log anyone in, it only checks the
 * access tokens issued by the authorization server (Keycloak by default) and applies the SMART scopes.
 */
@ConfigurationProperties(prefix = "smart")
public class SmartProperties {

	/** When false, every request is allowed without a token. Only for local development. */
	private boolean enabled = true;

	/** Token issuer ({@code iss}), e.g. http://localhost:8180/realms/fhir. */
	private String issuer;

	/** JSON Web Key Set of the issuer; defaults to Keycloak's {@code <issuer>/protocol/openid-connect/certs}. */
	private String jwksUri;

	/** Accepted audiences ({@code aud}); empty = do not check the audience. */
	private List<String> audiences = new ArrayList<>();

	/** Authorization and token endpoints published in /.well-known/smart-configuration; default to Keycloak's. */
	private String authorizationEndpoint;

	private String tokenEndpoint;

	/** Allowed clock difference when checking token times, in seconds. */
	private int clockSkewSeconds = 60;

	/** Token role (realm_access.roles) that may run administrative operations such as $import-payer-data. */
	private String adminRole = "fhir-admin";

	/**
	 * Role a user must have for {@code user/} scopes to count (staff of a provider or payer). The authorization
	 * server grants any optional scope a client asks for, so the role is what keeps patients to {@code patient/} scopes.
	 */
	private String userRole = "fhir-user";

	/** Role a client (client-credentials service account) must have for {@code system/} scopes to count. */
	private String systemRole = "fhir-system";

	/**
	 * Role of an insurance company's staff. Their {@code user/} scopes only reach the insurer's own members and
	 * records (see {@link InsurerAccess}); the insurer comes from the token claim {@code insurer}.
	 */
	private String insurerRole = "fhir-insurer";

	public String getInsurerRole() {
		return insurerRole;
	}

	public void setInsurerRole(String insurerRole) {
		this.insurerRole = insurerRole;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getIssuer() {
		return issuer;
	}

	public void setIssuer(String issuer) {
		this.issuer = issuer;
	}

	public String getJwksUri() {
		if (jwksUri == null || jwksUri.isBlank()) {
			return issuer == null ? null : stripSlash(issuer) + "/protocol/openid-connect/certs";
		}
		return jwksUri;
	}

	public void setJwksUri(String jwksUri) {
		this.jwksUri = jwksUri;
	}

	/**
	 * Where this server itself downloads the keys, for example Keycloak's internal address on the same machine;
	 * defaults to {@link #getJwksUri()}. Only {@code jwks-uri} is published to clients.
	 */
	private String jwksFetchUri;

	public String getJwksFetchUri() {
		return jwksFetchUri == null || jwksFetchUri.isBlank() ? getJwksUri() : jwksFetchUri;
	}

	public void setJwksFetchUri(String jwksFetchUri) {
		this.jwksFetchUri = jwksFetchUri;
	}

	public List<String> getAudiences() {
		return audiences;
	}

	public void setAudiences(List<String> audiences) {
		this.audiences = audiences;
	}

	public String getAuthorizationEndpoint() {
		if (authorizationEndpoint == null || authorizationEndpoint.isBlank()) {
			return issuer == null ? null : stripSlash(issuer) + "/protocol/openid-connect/auth";
		}
		return authorizationEndpoint;
	}

	public void setAuthorizationEndpoint(String authorizationEndpoint) {
		this.authorizationEndpoint = authorizationEndpoint;
	}

	public String getTokenEndpoint() {
		if (tokenEndpoint == null || tokenEndpoint.isBlank()) {
			return issuer == null ? null : stripSlash(issuer) + "/protocol/openid-connect/token";
		}
		return tokenEndpoint;
	}

	public void setTokenEndpoint(String tokenEndpoint) {
		this.tokenEndpoint = tokenEndpoint;
	}

	public int getClockSkewSeconds() {
		return clockSkewSeconds;
	}

	public void setClockSkewSeconds(int clockSkewSeconds) {
		this.clockSkewSeconds = clockSkewSeconds;
	}

	public String getAdminRole() {
		return adminRole;
	}

	public void setAdminRole(String adminRole) {
		this.adminRole = adminRole;
	}

	public String getUserRole() {
		return userRole;
	}

	public void setUserRole(String userRole) {
		this.userRole = userRole;
	}

	public String getSystemRole() {
		return systemRole;
	}

	public void setSystemRole(String systemRole) {
		this.systemRole = systemRole;
	}

	private static String stripSlash(String s) {
		return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
	}
}
