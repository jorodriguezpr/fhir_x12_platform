// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.jpa.starter.Application;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import ca.uhn.fhir.rest.client.api.ServerValidationModeEnum;
import ca.uhn.fhir.rest.server.exceptions.InvalidRequestException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.IntegerType;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.StringType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The whole feed against a running server: an H2 table stands in for the insurer's SQL Server table.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = {Application.class}, properties = {
		"spring.datasource.url=jdbc:h2:mem:dbfeedserver",
		"hapi.fhir.cr_enabled=false",
		"hapi.fhir.fhir_version=r4",
		"eligibility-feed.scheduler-enabled=false",
		"eligibility-feed.sources[0].name=bayshore",
		"eligibility-feed.sources[0].insurer=urn:test:payer|BHP",
		"eligibility-feed.sources[0].url=" + EligibilityFeedServerTest.SOURCE_URL,
		"eligibility-feed.sources[0].driver-class-name=org.h2.Driver",
		"eligibility-feed.sources[0].table=eligibility_member",
		"eligibility-feed.sources[0].max-end-percent=40"
})
class EligibilityFeedServerTest {

	static final String SOURCE_URL = "jdbc:h2:mem:EligibilityImportFeed;DB_CLOSE_DELAY=-1";

	@LocalServerPort
	private int port;

	@BeforeAll
	static void createInsurerTable() throws SQLException {
		sql("CREATE TABLE eligibility_member (member_id VARCHAR(40), contract_no VARCHAR(64), subscriber_id VARCHAR(40), relationship_code VARCHAR(10),"
				+ " last_name VARCHAR(60), first_name VARCHAR(60), birth_date DATE, gender VARCHAR(1), address_line1 VARCHAR(80),"
				+ " city VARCHAR(40), state VARCHAR(2), postal_code VARCHAR(10), group_number VARCHAR(20), plan_code VARCHAR(20),"
				+ " plan_name VARCHAR(60), coverage_type VARCHAR(20), coverage_start DATE, coverage_end DATE, status VARCHAR(20),"
				+ " copay_amount DECIMAL(9,2))");
		sql("INSERT INTO eligibility_member VALUES"
				+ " ('M100','CT-10045','M100','18','Navarro','Daniel','1985-05-15','M','123 Main Street','San Juan','PR','00901','GRP-1','GOLD','Gold PPO','medical','2026-01-01',NULL,'active',25.00),"
				+ " ('M101','CT-10045','M100','01','Navarro','Laura','1987-08-02','F','123 Main Street','San Juan','PR','00901','GRP-1','GOLD','Gold PPO','medical','2026-01-01',NULL,'active',25.00),"
				+ " ('M102','CT-10045','M100','19','Navarro','Mateo','2012-04-10','M','123 Main Street','San Juan','PR','00901','GRP-1','GOLD','Gold PPO','medical','2026-01-01',NULL,'active',25.00),"
				+ " ('M100','CT-10045','M100','18','Navarro','Daniel','1985-05-15','M','123 Main Street','San Juan','PR','00901','GRP-1','DENTAL','Dental Basic','dental','2026-01-01',NULL,'active',NULL),"
				+ " ('M200',NULL,'M200','18','Collins','Andrew','1980-03-20','M','48 Oak Avenue','Hartford','CT','06103','GRP-2','SILVER','Silver HMO','medical','2025-06-01',NULL,'active',40.00)");
	}

	private static void sql(String statement) throws SQLException {
		try (Connection c = DriverManager.getConnection(SOURCE_URL); Statement s = c.createStatement()) {
			s.execute(statement);
		}
	}

	private IGenericClient client() {
		FhirContext ctx = FhirContext.forR4Cached();
		ctx.getRestfulClientFactory().setServerValidationMode(ServerValidationModeEnum.NEVER);
		ctx.getRestfulClientFactory().setSocketTimeout(600 * 1000);
		return ctx.newRestfulGenericClient("http://localhost:" + port + "/fhir/");
	}

	private Map<String, Object> run(IGenericClient client) {
		Parameters in = new Parameters();
		in.addParameter("source", new StringType("bayshore"));
		in.addParameter("wait", new BooleanType(true));
		in.addParameter("requestedBy", new StringType("admin.test"));
		Parameters out = client.operation().onServer().named("$eligibility-feed-run").withParameters(in).execute();
		return out.getParameter().stream().filter(p -> !"error".equals(p.getName()))
				.collect(Collectors.toMap(Parameters.ParametersParameterComponent::getName,
						p -> p.getValue() instanceof IntegerType i ? (Object) i.getValue() : p.getValue().primitiveValue()));
	}

	private List<String> errors(Parameters out) {
		return out.getParameter().stream().filter(p -> "error".equals(p.getName())).map(p -> p.getValue().primitiveValue()).toList();
	}

	private Coverage coverage(IGenericClient client, String key) {
		Bundle b = client.search().forResource(Coverage.class)
				.where(Coverage.IDENTIFIER.exactly().systemAndCode("urn:eligibility-feed:bayshore:coverage", key))
				.returnBundle(Bundle.class).execute();
		assertEquals(1, b.getEntry().size(), key);
		return (Coverage) b.getEntryFirstRep().getResource();
	}

	private boolean inForce(IGenericClient client, String patientRef, String insurerRef) {
		CoverageEligibilityRequest req = new CoverageEligibilityRequest();
		req.setPatient(new Reference(patientRef));
		req.setInsurer(new Reference(insurerRef));
		req.setServiced(new org.hl7.fhir.r4.model.DateType(new Date()));
		Parameters in = new Parameters();
		in.addParameter().setName("resource").setResource(req);
		CoverageEligibilityResponse resp = client.operation().onType(CoverageEligibilityRequest.class).named("$submit")
				.withParameters(in).returnResourceType(CoverageEligibilityResponse.class).execute();
		return resp.getInsurance().stream().anyMatch(CoverageEligibilityResponse.InsuranceComponent::getInforce);
	}

	@Test
	void syncCreatesUpdatesAndEndsCoverage() throws SQLException {
		IGenericClient client = client();
		Organization insurer = new Organization().setName("Bayshore Health Plan");
		insurer.addIdentifier().setSystem("urn:test:payer").setValue("BHP");
		String insurerRef = "Organization/" + client.create().resource(insurer).execute().getId().getIdPart();

		// 0. Connection test: reads nothing into the FHIR store
		Parameters testOut = client.operation().onServer().named("$eligibility-feed-test")
				.withParameters(new Parameters().addParameter("source", "bayshore")).execute();
		assertTrue(((BooleanType) testOut.getParameter("ok").getValue()).booleanValue(), testOut.getParameter("message").getValue().primitiveValue());
		assertEquals(5, ((IntegerType) testOut.getParameter("rows").getValue()).getValue());
		assertEquals("Bayshore Health Plan", testOut.getParameter("insurer").getValue().primitiveValue());

		// 1. First run: 4 members (Daniel twice: medical and dental), 5 coverages
		Map<String, Object> first = run(client);
		assertEquals("success", first.get("outcome"), String.valueOf(first));
		assertEquals(5, first.get("rows"));
		assertEquals(4, first.get("patientsCreated"));
		assertEquals(5, first.get("coveragesCreated"));

		Coverage spouse = coverage(client, "M101:GOLD");
		assertEquals("M100", spouse.getSubscriberId());
		assertEquals("M101", FeedMapper.identifierValue(spouse, FeedMapper.MEMBER_ID_SYSTEM));
		assertEquals(insurerRef, spouse.getPayorFirstRep().getReference());
		assertEquals("spouse", spouse.getRelationship().getCodingFirstRep().getCode());
		Patient laura = client.read().resource(Patient.class).withUrl(spouse.getBeneficiary().getReference()).execute();
		assertEquals("Laura", laura.getNameFirstRep().getGivenAsSingleString());
		assertEquals("CT-10045", FeedMapper.identifierValue(laura, FeedMapper.CONTRACT_SYSTEM));
		Coverage daniel = coverage(client, "M100:GOLD");
		assertEquals(daniel.getBeneficiary().getReference(), spouse.getSubscriber().getReference());
		String mateoRef = coverage(client, "M102:GOLD").getBeneficiary().getReference();
		assertTrue(inForce(client, mateoRef, insurerRef), "a synced member is covered");

		// 2. Nothing changed: nothing is written
		Map<String, Object> second = run(client);
		assertEquals(0, second.get("patientsUpdated"));
		assertEquals(0, second.get("coveragesUpdated"));
		assertEquals(9, second.get("unchanged"));

		// 3. A changed address, a plan end date, a bad row
		sql("UPDATE eligibility_member SET address_line1 = '77 Harbor Road' WHERE member_id = 'M200'");
		sql("UPDATE eligibility_member SET coverage_end = '2026-12-31' WHERE member_id = 'M100' AND plan_code = 'DENTAL'");
		sql("INSERT INTO eligibility_member (member_id, last_name, first_name, birth_date, plan_code, coverage_start)"
				+ " VALUES ('M300', 'Reyes', NULL, '1990-01-01', 'GOLD', '2026-01-01')");
		Parameters in = new Parameters().addParameter("source", "bayshore").addParameter("wait", new BooleanType(true));
		Parameters thirdOut = client.operation().onServer().named("$eligibility-feed-run").withParameters(in).execute();
		Map<String, Object> third = thirdOut.getParameter().stream().filter(p -> !"error".equals(p.getName()))
				.collect(Collectors.toMap(Parameters.ParametersParameterComponent::getName,
						p -> p.getValue() instanceof IntegerType i ? (Object) i.getValue() : p.getValue().primitiveValue()));
		assertEquals("warning", third.get("outcome"));
		assertEquals(1, third.get("rejected"));
		assertEquals(1, third.get("patientsUpdated"));
		assertEquals(1, third.get("coveragesUpdated"));
		assertTrue(errors(thirdOut).get(0).contains("first_name is empty"), errors(thirdOut).toString());
		assertEquals("2026-12-31", coverage(client, "M100:DENTAL").getPeriod().getEndElement().getValueAsString());

		// 4. Mateo leaves the table: his coverage is cancelled today and no longer in force
		sql("DELETE FROM eligibility_member WHERE member_id IN ('M102', 'M300')");
		Map<String, Object> fourth = run(client);
		assertEquals("success", fourth.get("outcome"), String.valueOf(fourth));
		assertEquals(1, fourth.get("coveragesEnded"));
		Coverage mateo = coverage(client, "M102:GOLD");
		assertEquals(Coverage.CoverageStatus.CANCELLED, mateo.getStatus());
		assertEquals(LocalDate.now().toString(), mateo.getPeriod().getEndElement().getValueAsString());
		assertFalse(inForce(client, mateoRef, insurerRef), "an ended member is not covered");

		// 5. An emptied table does not end everyone (safety limit)
		sql("CREATE TABLE eligibility_backup AS SELECT * FROM eligibility_member");
		sql("DELETE FROM eligibility_member");
		Map<String, Object> fifth = run(client);
		assertEquals("warning", fifth.get("outcome"));
		assertEquals(0, fifth.get("coveragesEnded"));
		assertTrue(String.valueOf(fifth.get("message")).contains("none were ended"));
		assertEquals(Coverage.CoverageStatus.ACTIVE, coverage(client, "M200:SILVER").getStatus());
		sql("INSERT INTO eligibility_member SELECT * FROM eligibility_backup");

		// 6. Schedule and status
		Parameters sched = new Parameters().addParameter("source", "bayshore").addParameter("schedule", "0 0 2 * * *");
		client.operation().onServer().named("$eligibility-feed-schedule").withParameters(sched).execute();
		Parameters bad = new Parameters().addParameter("source", "bayshore").addParameter("schedule", "every day");
		assertThrows(InvalidRequestException.class,
				() -> client.operation().onServer().named("$eligibility-feed-schedule").withParameters(bad).execute());
		Parameters unknown = new Parameters().addParameter("source", "nobody").addParameter("wait", new BooleanType(true));
		assertThrows(ResourceNotFoundException.class,
				() -> client.operation().onServer().named("$eligibility-feed-run").withParameters(unknown).execute());

		Parameters status = client.operation().onServer().named("$eligibility-feed-status").withNoParameters(Parameters.class)
				.useHttpGet().execute();
		Parameters.ParametersParameterComponent source = status.getParameter().stream()
				.filter(p -> "source".equals(p.getName())).findFirst().orElseThrow();
		assertEquals("0 0 2 * * *", part(source, "schedule"));
		assertEquals("Bayshore Health Plan", part(source, "insurerName"));
		assertNotNull(part(source, "nextRun"));
		List<Parameters.ParametersParameterComponent> runs = status.getParameter().stream()
				.filter(p -> "run".equals(p.getName())).toList();
		assertEquals(5, runs.size());
		assertEquals("warning", part(runs.get(0), "outcome"), "newest first");
		assertEquals("admin.test", part(runs.get(runs.size() - 1), "user"));
		assertEquals("manual", part(runs.get(0), "trigger"));
	}

	private static String part(Parameters.ParametersParameterComponent p, String name) {
		return p.getPart().stream().filter(x -> name.equals(x.getName())).findFirst()
				.map(x -> x.getValue().primitiveValue()).orElse(null);
	}
}
