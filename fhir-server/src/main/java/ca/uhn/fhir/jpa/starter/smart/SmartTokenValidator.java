// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.net.MalformedURLException;
import java.net.URL;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

/**
 * Checks an OAuth2 bearer token (signature against the issuer's keys, issuer, expiry, audience) and
 * turns it into a {@link SmartPrincipal}.
 */
public class SmartTokenValidator {

	private final DefaultJWTProcessor<SecurityContext> processor;
	private final SmartProperties props;

	public SmartTokenValidator(SmartProperties props) {
		this(remoteKeys(props.getJwksFetchUri()), props);
	}

	/** For tests: use the given key source instead of downloading the issuer's keys. */
	public SmartTokenValidator(JWKSource<SecurityContext> keys, SmartProperties props) {
		processor = new DefaultJWTProcessor<>();
		processor.setJWSKeySelector(new JWSVerificationKeySelector<>(
				Set.of(JWSAlgorithm.RS256, JWSAlgorithm.RS384, JWSAlgorithm.RS512, JWSAlgorithm.ES256, JWSAlgorithm.PS256),
				keys));
		Set<String> audiences = props.getAudiences() == null || props.getAudiences().isEmpty()
				? null
				: new HashSet<>(props.getAudiences());
		JWTClaimsSet exact = props.getIssuer() == null ? null : new JWTClaimsSet.Builder().issuer(props.getIssuer()).build();
		DefaultJWTClaimsVerifier<SecurityContext> verifier =
				new DefaultJWTClaimsVerifier<>(audiences, exact, Set.of("exp", "iat"), null);
		verifier.setMaxClockSkew(props.getClockSkewSeconds());
		processor.setJWTClaimsSetVerifier(verifier);
		this.props = props;
	}

	private static JWKSource<SecurityContext> remoteKeys(String jwksUri) {
		if (jwksUri == null || jwksUri.isBlank()) {
			throw new IllegalStateException("smart.issuer (or smart.jwks-uri) must be set when smart.enabled is true");
		}
		try {
			return JWKSourceBuilder.create(new URL(jwksUri)).retrying(true).build();
		} catch (MalformedURLException e) {
			throw new IllegalStateException("smart.jwks-uri is not a valid URL: " + jwksUri, e);
		}
	}

	/** @throws InvalidTokenException when the token is missing, malformed, expired or not signed by the issuer. */
	public SmartPrincipal validate(String bearerToken) {
		if (bearerToken == null || bearerToken.isBlank()) {
			throw new InvalidTokenException("missing token");
		}
		JWTClaimsSet claims;
		try {
			claims = processor.process(bearerToken, null);
		} catch (ParseException | BadJOSEException | JOSEException e) {
			throw new InvalidTokenException(e.getMessage());
		}
		try {
			List<String> scopes = new ArrayList<>();
			Object scope = claims.getClaim("scope");
			if (scope instanceof String s) {
				scopes.add(s);
			} else if (scope instanceof Collection<?> c) {
				c.forEach(x -> scopes.add(String.valueOf(x)));
			}
			Object scp = claims.getClaim("scp");
			if (scp instanceof Collection<?> c) {
				c.forEach(x -> scopes.add(String.valueOf(x)));
			}
			Set<String> roles = new HashSet<>();
			Map<String, Object> realmAccess = claims.getJSONObjectClaim("realm_access");
			if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> c) {
				c.forEach(x -> roles.add(String.valueOf(x)));
			}
			String subject = claims.getStringClaim("preferred_username") != null
					? claims.getStringClaim("preferred_username")
					: claims.getSubject();
			// user/ scopes need the user role, system/ scopes the system role (see SmartProperties)
			List<SmartScope> granted = SmartScope.parseAll(scopes).stream()
					.filter(s -> s.context() != SmartScope.Context.USER || roles.contains(props.getUserRole()))
					.filter(s -> s.context() != SmartScope.Context.SYSTEM || roles.contains(props.getSystemRole()))
					.toList();
			boolean admin = roles.contains(props.getAdminRole());
			boolean insurerStaff = !admin && roles.contains(props.getInsurerRole());
			return new SmartPrincipal(subject, claims.getStringClaim("patient"), claims.getStringClaim("fhirUser"),
					granted, admin, insurerStaff, insurerStaff ? claims.getStringClaim("insurer") : null);
		} catch (ParseException e) {
			throw new InvalidTokenException("unreadable claims: " + e.getMessage());
		}
	}

	/**
	 * The caller's identity and SMART permissions, taken from a valid token. {@code insurerStaff}: staff of an
	 * insurance company (insurer role, not admin), whose {@code user/} scopes are limited to the insurer named by
	 * {@code insurer} (the token's insurer claim: "Organization/{id}" or an identifier "system|value").
	 */
	public record SmartPrincipal(String subject, String patientId, String fhirUser, List<SmartScope> scopes,
			boolean admin, boolean insurerStaff, String insurer) {

		public SmartPrincipal(String subject, String patientId, String fhirUser, List<SmartScope> scopes, boolean admin) {
			this(subject, patientId, fhirUser, scopes, admin, false, null);
		}
	}

	public static class InvalidTokenException extends RuntimeException {
		public InvalidTokenException(String message) {
			super(message);
		}
	}
}
