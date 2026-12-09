// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.jpa.starter.payer.FhirR4Validation;
import ca.uhn.fhir.jpa.starter.payer.Row;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.Enumerations.AdministrativeGender;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Reference;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeedRowMapperTest {

	private static final FhirContext CTX = FhirContext.forR4Cached();

	private static Row row(Object... extra) {
		Object[] base = {"member_id", "M100", "contract_no", "CT-10045", "subscriber_id", "M100", "relationship_code", "18", "last_name", "Navarro",
				"first_name", "Daniel", "birth_date", java.sql.Date.valueOf("1985-05-15"), "gender", "M",
				"address_line1", "123 Main Street", "city", "San Juan", "state", "pr", "postal_code", "00901",
				"phone", "555-0101", "group_number", "GRP-1", "group_name", "Acme Employees", "plan_code", "GOLD",
				"plan_name", "Gold PPO", "coverage_type", "Medical", "network", "National",
				"coverage_start", "2026-01-01", "copay_amount", "25.00", "deductible_amount", "500"};
		Object[] all = new Object[base.length + extra.length];
		System.arraycopy(base, 0, all, 0, base.length);
		System.arraycopy(extra, 0, all, base.length, extra.length);
		return Row.of(all);
	}

	@Test
	void readsARowWithX12Codes() {
		FeedRow.Parsed p = FeedRow.parse(row(), 1);
		assertNull(p.error());
		FeedRow r = p.row();
		assertEquals("self", r.relationship());
		assertEquals(AdministrativeGender.MALE, r.gender());
		assertEquals(LocalDate.of(1985, 5, 15), r.birthDate());
		assertEquals(LocalDate.of(2026, 1, 1), r.coverageStart());
		assertEquals("PR", r.state());
		assertEquals("medical", r.coverageType());
		assertEquals("M100:GOLD", r.coverageKey());
		assertTrue(r.active());
	}

	@Test
	void relationshipAndGenderCodes() {
		assertEquals("spouse", FeedRow.relationship("01", "M2", "M1"));
		assertEquals("child", FeedRow.relationship("19", "M3", "M1"));
		assertEquals("self", FeedRow.relationship(null, "M1", "M1"));
		assertEquals("other", FeedRow.relationship(null, "M4", "M1"));
		assertNull(FeedRow.relationship("ZZ", "M4", "M1"));
		assertEquals(AdministrativeGender.FEMALE, FeedRow.gender("f"));
		assertEquals(AdministrativeGender.UNKNOWN, FeedRow.gender(null));
		assertNull(FeedRow.gender("Q"));
	}

	@Test
	void rejectsBadRowsWithReadableReasons() {
		FeedRow.Parsed p = FeedRow.parse(row("first_name", null, "birth_date", "15/05/1985", "status", "active",
				"coverage_end", "2025-01-01", "relationship_code", "ZZ"), 7);
		assertNull(p.row());
		assertEquals("M100", p.memberId());
		assertTrue(p.error().contains("first_name is empty"), p.error());
		assertTrue(p.error().contains("birth_date '15/05/1985' is not a date"), p.error());
		assertTrue(p.error().contains("coverage_end is before coverage_start"), p.error());
		assertTrue(p.error().contains("relationship_code 'ZZ' is not known"), p.error());
	}

	@Test
	void contractNumberIsOptionalButChecked() {
		assertNull(FeedRow.parse(row("contract_no", null), 1).row().contractNo());
		FeedRow.Parsed bad = FeedRow.parse(row("contract_no", "CT 10045/A"), 1);
		assertNull(bad.row());
		assertTrue(bad.error().contains("contract_no"), bad.error());

		Patient p = new Patient();
		p.addIdentifier().setSystem(FeedMapper.CONTRACT_SYSTEM).setValue("OLD-1");
		FeedMapper.applyPatient(p, FeedRow.parse(row("contract_no", null), 1).row(), "bayshore");
		assertEquals("OLD-1", FeedMapper.identifierValue(p, FeedMapper.CONTRACT_SYSTEM), "kept when the table has none");
		FeedMapper.applyPatient(p, FeedRow.parse(row(), 1).row(), "bayshore");
		assertEquals("CT-10045", FeedMapper.identifierValue(p, FeedMapper.CONTRACT_SYSTEM));
		assertEquals(1, p.getIdentifier().stream().filter(i -> FeedMapper.CONTRACT_SYSTEM.equals(i.getSystem())).count());
	}

	@Test
	void terminatedStatusMeansNotActive() {
		assertFalse(FeedRow.parse(row("status", "Terminated"), 1).row().active());
		assertTrue(FeedRow.parse(row("status", "A"), 1).row().active());
	}

	@Test
	void mapsToValidPatientAndCoverage() {
		FeedRow r = FeedRow.parse(row(), 1).row();
		Patient p = new Patient();
		FeedMapper.applyPatient(p, r, "bayshore");
		assertEquals("M100", FeedMapper.identifierValue(p, "urn:eligibility-feed:bayshore:member"));
		assertEquals("CT-10045", FeedMapper.identifierValue(p, FeedMapper.CONTRACT_SYSTEM));
		assertEquals("Navarro", p.getNameFirstRep().getFamily());
		assertEquals("1985-05-15", p.getBirthDateElement().getValueAsString());
		assertEquals("bayshore", p.getMeta().getTag(FeedMapper.TAG_SYSTEM, "bayshore").getCode());

		Coverage c = new Coverage();
		Reference member = new Reference("Patient/1");
		FeedMapper.applyCoverage(c, r, "bayshore", member, member, new Reference("Organization/9"));
		assertEquals("M100:GOLD", FeedMapper.identifierValue(c, "urn:eligibility-feed:bayshore:coverage"));
		assertEquals("M100", c.getSubscriberId());
		assertEquals("M100", FeedMapper.identifierValue(c, FeedMapper.MEMBER_ID_SYSTEM));
		assertEquals(Coverage.CoverageStatus.ACTIVE, c.getStatus());
		assertEquals("Organization/9", c.getPayorFirstRep().getReference());
		assertEquals(2, c.getClass_().size());
		assertEquals(2, c.getCostToBeneficiary().size());

		List<String> problems = new java.util.ArrayList<>(FhirR4Validation.errors(p));
		problems.addAll(FhirR4Validation.errors(c));
		assertTrue(problems.isEmpty(), String.join("\n", problems));
	}

	@Test
	void keepsWhatTheFeedDoesNotCarryAndDetectsChanges() {
		FeedRow r = FeedRow.parse(row(), 1).row();
		Patient p = new Patient();
		FeedMapper.applyPatient(p, r, "bayshore");
		p.addTelecom().setSystem(ContactPoint.ContactPointSystem.FAX).setValue("555-9999"); // added in the portal
		p.getNameFirstRep().setFamily("Navaro"); // typo made in the portal

		Patient again = p.copy();
		FeedMapper.applyPatient(again, r, "bayshore");
		assertFalse(FeedMapper.sameContent(CTX, p, again), "the insurer's name wins");
		assertEquals("Navarro", again.getNameFirstRep().getFamily());
		assertTrue(again.getTelecom().stream().anyMatch(t -> t.getSystem() == ContactPoint.ContactPointSystem.FAX));

		Patient third = again.copy();
		FeedMapper.applyPatient(third, r, "bayshore");
		assertTrue(FeedMapper.sameContent(CTX, again, third), "no change the second time");
	}

	@Test
	void endingAMemberCancelsAndSetsTheEndDate() {
		FeedRow r = FeedRow.parse(row(), 1).row();
		Coverage c = new Coverage();
		Reference member = new Reference("Patient/1");
		FeedMapper.applyCoverage(c, r, "bayshore", member, member, new Reference("Organization/9"));
		LocalDate today = LocalDate.of(2026, 12, 8);
		assertTrue(FeedMapper.end(c, today));
		assertEquals(Coverage.CoverageStatus.CANCELLED, c.getStatus());
		assertNotNull(c.getPeriod().getEnd());
		assertEquals("2026-12-08", c.getPeriod().getEndElement().getValueAsString());
		assertFalse(FeedMapper.end(c, today), "already ended");
	}

	@Test
	void sourceSettingsAreChecked() {
		EligibilityFeedProperties.Source s = new EligibilityFeedProperties.Source();
		s.setName("Bad Name");
		s.setTable("x; DROP TABLE y");
		List<String> problems = s.problems();
		assertTrue(problems.stream().anyMatch(m -> m.startsWith("name")));
		assertTrue(problems.stream().anyMatch(m -> m.startsWith("insurer")));
		assertTrue(problems.stream().anyMatch(m -> m.startsWith("url")));
		assertTrue(problems.stream().anyMatch(m -> m.startsWith("table")));
	}

	@Test
	void tokenValuesAreEscaped() {
		assertEquals("A\\,B\\|C", EligibilityFeedService.escape("A,B|C"));
	}
}
