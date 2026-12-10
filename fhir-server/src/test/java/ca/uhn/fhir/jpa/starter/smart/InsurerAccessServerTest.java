// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.PaymentReconciliation;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.Reference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.jpa.starter.Application;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import ca.uhn.fhir.rest.client.api.ServerValidationModeEnum;
import ca.uhn.fhir.rest.client.interceptor.BearerTokenAuthInterceptor;
import ca.uhn.fhir.rest.server.exceptions.ForbiddenOperationException;

/**
 * Insurer staff only reach their own records and members, with real signed tokens against a running server.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {Application.class}, properties = {
		"spring.datasource.url=jdbc:h2:mem:dbinsureraccess",
		"hapi.fhir.cr_enabled=false",
		"hapi.fhir.fhir_version=r4",
		"eligibility-feed.scheduler-enabled=false",
		"smart.enabled=true",
		"smart.issuer=" + InsurerAccessServerTest.ISSUER,
		"smart.audiences=fhir-server"
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class InsurerAccessServerTest {

	static final String ISSUER = "http://localhost:8180/realms/fhir";
	private static final RSAKey KEY;
	private static final HttpServer JWKS;

	static {
		try {
			KEY = new RSAKeyGenerator(2048).keyID("test").generate();
			JWKS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
			JWKS.createContext("/jwks", x -> {
				x.getResponseHeaders().add("Content-Type", "application/json");
				x.sendResponseHeaders(200, body.length);
				try (OutputStream o = x.getResponseBody()) {
					o.write(body);
				}
			});
			JWKS.start();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	@DynamicPropertySource
	static void keys(DynamicPropertyRegistry registry) {
		registry.add("smart.jwks-fetch-uri", () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/jwks");
	}

	@AfterAll
	void stop() {
		JWKS.stop(0);
	}

	@LocalServerPort
	private int port;

	private String orgA;
	private String orgB;
	private String onlyA;
	private String onlyB;
	private String both;
	private String nobody;
	private String coverageBofBoth;
	private String claimA;
	private String claimBofBoth;

	private IGenericClient as(Map<String, Object> claims) throws Exception {
		JWTClaimsSet.Builder b = new JWTClaimsSet.Builder().issuer(ISSUER).subject("u").audience("fhir-server")
				.issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + 3_600_000));
		claims.forEach(b::claim);
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), b.build());
		jwt.sign(new RSASSASigner(KEY));
		FhirContext ctx = FhirContext.forR4Cached();
		ctx.getRestfulClientFactory().setServerValidationMode(ServerValidationModeEnum.NEVER);
		ctx.getRestfulClientFactory().setSocketTimeout(600 * 1000);
		IGenericClient client = ctx.newRestfulGenericClient("http://localhost:" + port + "/fhir/");
		client.registerInterceptor(new BearerTokenAuthInterceptor(jwt.serialize()));
		return client;
	}

	private IGenericClient admin() throws Exception {
		return as(Map.of("scope", "openid user/*.cruds", "realm_access", Map.of("roles", List.of("fhir-admin", "fhir-user"))));
	}

	private IGenericClient staff() throws Exception {
		return as(Map.of("scope", "openid user/*.cruds", "realm_access", Map.of("roles", List.of("fhir-user"))));
	}

	private IGenericClient insurer(String claim) throws Exception {
		return as(Map.of("scope", "openid user/*.cruds", "insurer", claim,
				"realm_access", Map.of("roles", List.of("fhir-insurer", "fhir-user"))));
	}

	private static String create(IGenericClient c, IBaseResource r) {
		return c.create().resource(r).execute().getId().toUnqualifiedVersionless().getValue();
	}

	private static Patient patient(String family) {
		Patient p = new Patient();
		p.addName().setFamily(family).addGiven("Test");
		p.setGender(Enumerations.AdministrativeGender.UNKNOWN);
		return p;
	}

	private static Coverage coverage(String patient, String payor) {
		Coverage c = new Coverage();
		c.setStatus(Coverage.CoverageStatus.ACTIVE);
		c.setBeneficiary(new Reference(patient));
		c.addPayor(new Reference(payor));
		return c;
	}

	private static Claim claim(String patient, String insurer) {
		Claim c = new Claim();
		c.setStatus(Claim.ClaimStatus.ACTIVE);
		c.setUse(Claim.Use.CLAIM);
		c.setPatient(new Reference(patient));
		c.setInsurer(new Reference(insurer));
		c.setCreated(new Date());
		return c;
	}

	private static PaymentReconciliation payment(String issuer) {
		PaymentReconciliation p = new PaymentReconciliation();
		p.setStatus(PaymentReconciliation.PaymentReconciliationStatus.ACTIVE);
		p.setCreated(new Date());
		p.setPaymentDate(new Date());
		p.setPaymentAmount(new Money().setValue(10).setCurrency("USD"));
		p.setPaymentIssuer(new Reference(issuer));
		return p;
	}

	@BeforeAll
	void data() throws Exception {
		IGenericClient a = admin();
		Organization oa = new Organization().setName("Plan A");
		oa.addIdentifier().setSystem("urn:test:payer").setValue("A");
		Organization ob = new Organization().setName("Plan B");
		ob.addIdentifier().setSystem("urn:test:payer").setValue("B");
		orgA = create(a, oa);
		orgB = create(a, ob);
		onlyA = create(a, patient("OnlyA"));
		onlyB = create(a, patient("OnlyB"));
		both = create(a, patient("Both"));
		nobody = create(a, patient("Nobody"));
		create(a, coverage(onlyA, orgA));
		create(a, coverage(onlyB, orgB));
		create(a, coverage(both, orgA));
		coverageBofBoth = create(a, coverage(both, orgB));
		claimA = create(a, claim(onlyA, orgA));
		create(a, claim(onlyB, orgB));
		claimBofBoth = create(a, claim(both, orgB));
		create(a, payment(orgA));
		create(a, payment(orgB));
		create(a, new Practitioner().addName(new org.hl7.fhir.r4.model.HumanName().setFamily("Shared")));
	}

	private static Set<String> ids(IGenericClient c, Class<? extends IBaseResource> type) {
		Bundle b = c.search().forResource(type).count(200).returnBundle(Bundle.class).execute();
		return b.getEntry().stream().map(e -> e.getResource().getIdElement().toUnqualifiedVersionless().getValue())
				.collect(Collectors.toCollection(TreeSet::new));
	}

	@Test
	void insurerSeesOnlyItsMembersAndRecords() throws Exception {
		IGenericClient a = insurer("urn:test:payer|A");
		Set<String> patients = ids(a, Patient.class);
		assertTrue(patients.containsAll(Set.of(onlyA, both)), "patients with plan A coverage: " + patients);
		assertTrue(!patients.contains(onlyB) && !patients.contains(nobody), "and no others: " + patients);
		Set<String> coverages = ids(a, Coverage.class);
		assertTrue(coverages.size() >= 2, coverages.toString());
		for (String id : coverages) {
			Coverage c = a.read().resource(Coverage.class).withId(id).execute();
			assertEquals(orgA, c.getPayorFirstRep().getReference());
		}
		assertEquals(Set.of(claimA), ids(a, Claim.class));
		assertEquals(1, ids(a, PaymentReconciliation.class).size());
		assertEquals(1, ids(a, Practitioner.class).size(), "the provider directory is shared");
		assertTrue(ids(a, Organization.class).containsAll(Set.of(orgA, orgB)), "so are insurers and facilities");

		assertNotNull(a.read().resource(Patient.class).withId(both).execute());
		assertThrows(ForbiddenOperationException.class, () -> a.read().resource(Patient.class).withId(onlyB).execute());
		assertThrows(ForbiddenOperationException.class, () -> a.read().resource(Patient.class).withId(nobody).execute());
		assertThrows(ForbiddenOperationException.class, () -> a.read().resource(Coverage.class).withId(coverageBofBoth).execute(),
				"a shared member's coverage with another plan");
		assertThrows(ForbiddenOperationException.class, () -> a.read().resource(Claim.class).withId(claimBofBoth).execute(),
				"a shared member's claim to another plan");
		Bundle bothClaims = a.search().forResource(Claim.class).where(Claim.PATIENT.hasId(both)).returnBundle(Bundle.class).execute();
		assertEquals(0, bothClaims.getEntry().size(), "searching a shared member's claims finds only plan A's");

		IGenericClient b = insurer("urn:test:payer|B");
		assertEquals(new TreeSet<>(Set.of(onlyB, both)), ids(b, Patient.class));
		assertEquals(2, ids(b, Claim.class).size());
	}

	@Test
	void insurerWritesStayWithinItsReach() throws Exception {
		IGenericClient a = insurer("urn:test:payer|A");
		Patient added = patient("AddedByA");
		added.getMeta().addTag(InsurerAccess.CREATED_BY, orgA, "Added by this insurer");
		String id = create(a, added);
		assertNotNull(a.read().resource(Patient.class).withId(id).execute(), "a patient the insurer added is visible at once");
		create(a, coverage(id, orgA));
		assertThrows(ForbiddenOperationException.class, () -> create(a, coverage(id, orgB)), "coverage of another plan");
		assertThrows(ForbiddenOperationException.class, () -> create(a, claim(onlyB, orgB)));

		Patient other = admin().read().resource(Patient.class).withId(onlyB).execute();
		other.getNameFirstRep().setFamily("Changed");
		assertThrows(ForbiddenOperationException.class, () -> a.update().resource(other).execute(), "another plan's member");

		Coverage stolen = admin().read().resource(Coverage.class).withId(coverageBofBoth).execute();
		stolen.getPayor().clear();
		stolen.addPayor(new Reference(orgA));
		assertThrows(ForbiddenOperationException.class, () -> a.update().resource(stolen).execute(),
				"taking over another plan's coverage");
	}

	@Test
	void staffAndUnknownInsurers() throws Exception {
		assertTrue(ids(staff(), Patient.class).containsAll(Set.of(onlyA, onlyB, both, nobody)), "provider staff see everyone");
		IGenericClient unknown = insurer("urn:test:payer|NOPE");
		assertEquals(Set.of(), ids(unknown, Patient.class), "an insurer that is not found sees no patients");
		assertEquals(Set.of(), ids(unknown, Claim.class));
		assertEquals(1, ids(unknown, Practitioner.class).size());
	}
}
