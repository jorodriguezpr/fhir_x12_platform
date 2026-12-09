// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.InvalidTokenException;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;

class SmartSecurityTest {

	private static final String ISSUER = "http://localhost:8180/realms/fhir";
	private static RSAKey key;
	private static RSAKey otherKey;
	private static SmartTokenValidator validator;

	@BeforeAll
	static void keys() throws Exception {
		key = new RSAKeyGenerator(2048).keyID("k1").generate();
		otherKey = new RSAKeyGenerator(2048).keyID("k1").generate();
		SmartProperties props = new SmartProperties();
		props.setIssuer(ISSUER);
		props.setAudiences(List.of("fhir-server"));
		validator = new SmartTokenValidator(new ImmutableJWKSet<>(new JWKSet(key.toPublicJWK())), props);
	}

	private static String token(RSAKey signWith, String issuer, String aud, Date exp, Map<String, Object> claims) throws Exception {
		JWTClaimsSet.Builder b = new JWTClaimsSet.Builder().issuer(issuer).subject("u1").audience(aud)
				.issueTime(new Date()).expirationTime(exp);
		claims.forEach(b::claim);
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signWith.getKeyID()).build(), b.build());
		jwt.sign(new RSASSASigner(signWith));
		return jwt.serialize();
	}

	private static Date inOneHour() {
		return new Date(System.currentTimeMillis() + 3_600_000);
	}

	@Test
	void scopes() {
		SmartScope v1 = SmartScope.parse("user/Claim.read").orElseThrow();
		assertTrue(v1.read() && v1.search() && !v1.canWrite());
		SmartScope w = SmartScope.parse("system/*.write").orElseThrow();
		assertTrue(w.allTypes() && w.create() && w.update() && w.delete() && !w.read());
		SmartScope v2 = SmartScope.parse("patient/Coverage.rs").orElseThrow();
		assertEquals(SmartScope.Context.PATIENT, v2.context());
		assertTrue(v2.read() && v2.search() && !v2.create());
		assertTrue(SmartScope.parse("user/Claim.cruds?status=active").isPresent());
		assertTrue(SmartScope.parse("openid").isEmpty());
		assertTrue(SmartScope.parse("user/Claim.sr").isEmpty(), "v2 letters must be in c-r-u-d-s order");
		assertEquals(3, SmartScope.parseAll(List.of("openid user/Patient.read  user/Claim.cruds", "patient/*.rs")).size());
	}

	@Test
	void validTokenGivesScopesPatientAndAdmin() throws Exception {
		SmartPrincipal p = validator.validate(token(key, ISSUER, "fhir-server", inOneHour(), Map.of(
				"scope", "openid patient/*.rs launch/patient", "patient", "1051", "preferred_username", "daniel",
				"realm_access", Map.of("roles", List.of("fhir-admin")))));
		assertEquals("daniel", p.subject());
		assertEquals("1051", p.patientId());
		assertEquals(1, p.scopes().size());
		assertTrue(p.admin());
	}

	@Test
	void userAndSystemScopesNeedTheirRole() throws Exception {
		SmartPrincipal noRole = validator.validate(token(key, ISSUER, "fhir-server", inOneHour(), Map.of(
				"scope", "openid user/*.cruds system/*.read patient/*.rs", "patient", "1052")));
		assertEquals(1, noRole.scopes().size(), "only the patient scope counts without roles: " + noRole.scopes());
		assertEquals(SmartScope.Context.PATIENT, noRole.scopes().get(0).context());

		SmartPrincipal staff = validator.validate(token(key, ISSUER, "fhir-server", inOneHour(), Map.of(
				"scope", "openid user/*.cruds system/*.read", "realm_access", Map.of("roles", List.of("fhir-user")))));
		assertEquals(1, staff.scopes().size());
		assertEquals(SmartScope.Context.USER, staff.scopes().get(0).context());

		SmartPrincipal service = validator.validate(token(key, ISSUER, "fhir-server", inOneHour(), Map.of(
				"scope", "system/*.read", "realm_access", Map.of("roles", List.of("fhir-system")))));
		assertEquals(SmartScope.Context.SYSTEM, service.scopes().get(0).context());
	}

	@Test
	void badTokensAreRefused() throws Exception {
		assertThrows(InvalidTokenException.class, () -> validator.validate(null));
		assertThrows(InvalidTokenException.class, () -> validator.validate("not-a-jwt"));
		assertThrows(InvalidTokenException.class, () -> validator.validate(token(otherKey, ISSUER, "fhir-server", inOneHour(), Map.of())),
				"signed by another key");
		assertThrows(InvalidTokenException.class, () -> validator.validate(token(key, "http://evil/realms/fhir", "fhir-server", inOneHour(), Map.of())),
				"wrong issuer");
		assertThrows(InvalidTokenException.class, () -> validator.validate(token(key, ISSUER, "other-api", inOneHour(), Map.of())),
				"wrong audience");
		assertThrows(InvalidTokenException.class, () -> validator.validate(token(key, ISSUER, "fhir-server",
				new Date(System.currentTimeMillis() - 600_000), Map.of())), "expired");
	}

	@Test
	void readOnlyScopeGivesNoWriteRules() {
		SmartPrincipal reader = new SmartPrincipal("u", null, null, SmartScope.parseAll(List.of("user/Claim.read")), false);
		String rules = SmartAuthorizationInterceptor.rulesFor(reader).toString();
		assertTrue(rules.contains("op=READ") && rules.contains("appliesToTypes=[Claim]"), rules);
		assertFalse(rules.contains("op=WRITE") || rules.contains("op=CREATE") || rules.contains("op=DELETE"), rules);
		assertFalse(rules.contains("$submit"), rules);

		SmartPrincipal writer = new SmartPrincipal("w", null, null, SmartScope.parseAll(List.of("user/Claim.cruds")), false);
		String w = SmartAuthorizationInterceptor.rulesFor(writer).toString();
		assertTrue(w.contains("op=$submit") && w.contains("op=CREATE"), w);

		SmartPrincipal patient = new SmartPrincipal("p", "1051", null, SmartScope.parseAll(List.of("patient/*.rs")), false);
		String p = SmartAuthorizationInterceptor.rulesFor(patient).toString();
		assertTrue(p.contains("classifierCompartmentName=Patient") && p.contains("Patient/1051"), p);
		assertTrue(p.contains("appliesToTypes=[Organization]") && p.contains("appliesToTypes=[Practitioner]"),
				"patient read scopes may read the provider / plan directory: " + p);
		assertFalse(p.contains("appliesToTypes=[Patient]"), "but not other patients: " + p);

		SmartPrincipal noPatient = new SmartPrincipal("p", null, null, SmartScope.parseAll(List.of("patient/*.rs")), false);
		assertFalse(SmartAuthorizationInterceptor.rulesFor(noPatient).toString().contains("op=READ"),
				"a patient scope without a patient in the token gives nothing");
	}
}
