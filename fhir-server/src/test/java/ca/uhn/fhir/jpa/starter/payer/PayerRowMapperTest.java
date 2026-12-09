// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.junit.jupiter.api.Test;

/** Rows shaped like the real payer database must become valid FHIR R4 resources. */
class PayerRowMapperTest {

	private static final Timestamp NOW = Timestamp.valueOf("2026-03-14 10:00:00");

	private static void assertValid(IBaseResource r) {
		List<String> errors = FhirR4Validation.errors(r);
		assertTrue(errors.isEmpty(), r.fhirType() + " is not valid FHIR R4:\n" + String.join("\n", errors)
				+ "\n" + FhirR4Validation.CTX.newJsonParser().setPrettyPrint(true).encodeResourceToString(r));
	}

	@Test
	void organizationPatientPractitioner() {
		assertValid(PayerRowMapper.organization(Row.of("payor_id", "INS-BHP-001", "organization_name", "Bayshore Health Plan",
				"organization_type_code", "ins", "organization_type_display", "Insurance Company", "active", true,
				"address_street", "1 Main St", "address_city", "Chicago", "address_state", "IL", "phone", "555-0100",
				"identifier_system", "http://example.org/payers", "identifier_value", "BC-CORP-001")));
		assertValid(PayerRowMapper.patient(Row.of("patient_id", "1051", "identifier_system", "urn:x", "identifier_value", "1051",
				"given_names", "Daniel James", "family_name", "Navarro", "gender", "male", "birth_date", Date.valueOf("1985-05-15"),
				"email", "a@example.org", "active", true, "managing_organization", "Organization/INS-BHP-001")));
		assertValid(PayerRowMapper.practitioner(Row.of("practitioner_id", "PROV-001", "identifier_system",
				"http://hl7.org/fhir/sid/us-npi", "identifier_value", "1992100010", "given_names", "Michael", "family_name",
				"Johnson", "prefix", "Dr.", "specialty_code", "207RC0000X", "specialty_display", "Cardiology", "active", true)));
	}

	@Test
	void coverageMovesCardNumberAndPlan() {
		Coverage c = PayerRowMapper.coverage(Row.of("coverage_id", "COV-1", "status", "active", "type_code", "medical",
				"beneficiary_patient_id", "1054", "subscriber_id", "1051", "subscriber_id_number", "SUB-1051-001",
				"policy_holder_id", "1051", "payor_id", "INS-BHP-001", "period_start", Date.valueOf("2024-01-01"),
				"period_end", Date.valueOf("2024-12-31"), "relationship_code", "child", "plan_class_type", "group",
				"plan_class_value", "GROUP-001", "order_preference", 2, "dependent_number", "02",
				"copay_type", "copay", "copay_value", new BigDecimal("25.00")),
				List.of(Row.of("cost_type", "copaypct", "value_percentage", new BigDecimal("20"))), true);
		assertEquals("SUB-1051-001", c.getSubscriberId());
		assertEquals("Patient?identifier=urn:payerdb:patient|1051", c.getSubscriber().getReference());
		assertEquals("group", c.getClass_FirstRep().getType().getCodingFirstRep().getCode());
		assertValid(c);
	}

	@Test
	void eligibilityRequestAndResponseHaveRequiredElements() {
		CoverageEligibilityRequest q = PayerRowMapper.eligibilityRequest(Row.of("eligibility_request_id", "ELIG-REQ-001",
				"status", "active", "purpose", "validation", "patient_id", "1051", "insurer_id", "INS-BHP-001",
				"coverage_id", "COV-1051-BHP-001", "created_date", NOW), List.of());
		assertEquals(1, q.getPurpose().size());
		assertValid(q);
		CoverageEligibilityResponse s = PayerRowMapper.eligibilityResponse(Row.of("response_id", "ELIG-RESP-001",
				"status", "active", "request_id", "ELIG-REQ-001", "patient_id", "1051", "insurer_id", "INS-BHP-001",
				"outcome", "complete", "created_date", NOW, "is_eligible", true, "coverage_id", "COV-1051-BHP-001",
				"eligible_from", Date.valueOf("2024-01-15"), "eligible_until", Date.valueOf("2025-01-14")), "validation",
				List.of(Row.of("category_code", "medical", "copay_amount", new BigDecimal("30"), "deductible_month",
						new BigDecimal("1500"), "deductible_remaining", new BigDecimal("500"), "is_in_network", true)));
		assertTrue(s.getInsuranceFirstRep().getInforce());
		// deductible 1500 with 500 remaining: 1000 used
		assertEquals(0, s.getInsuranceFirstRep().getItemFirstRep().getBenefit().get(1).getUsedMoney().getValue().compareTo(new BigDecimal("1000")));
		assertValid(s);
	}

	@Test
	void claimNumbersItemsPerClaimAndLinksCoverage() {
		Claim c = PayerRowMapper.claim(Row.of("claim_id", "CLM-2025-001", "status", "active", "type_code", "professional",
				"use", "claim", "patient_id", "1052", "provider_id", "PROV-003", "insurer_id", "INS-CHA-001",
				"facility_id", "FAC-URGENT-001", "billable_period_start", Date.valueOf("2025-02-10"),
				"billable_period_end", Date.valueOf("2025-02-10"), "created_date", NOW, "priority_code", "normal",
				"primary_diagnosis_code", "J06.9", "total_amount", new BigDecimal("250.00"), "coverage_id", "COV-1052-CHA-001"),
				"Practitioner",
				List.of(Row.of("item_sequence", 5, "product_or_service_code", "99213", "quantity", 1, "unit_price", new BigDecimal("150")),
						Row.of("item_sequence", 11, "product_or_service_code", "87880", "quantity", 1, "unit_price", new BigDecimal("100"),
								"diagnosis_code", "J02.0")));
		assertEquals(1, c.getItem().get(0).getSequence());
		assertEquals(2, c.getItem().get(1).getSequence());
		assertEquals(2, c.getDiagnosis().size());
		assertEquals("Coverage?identifier=urn:payerdb:coverage|COV-1052-CHA-001", c.getInsuranceFirstRep().getCoverage().getReference());
		assertValid(c);
	}

	@Test
	void claimResponseGroupsAdjudicationsAndHasPaymentType() {
		ClaimResponse s = PayerRowMapper.claimResponse(Row.of("response_id", "RESP-1", "status", "active", "type_code",
				"professional", "use", "claim", "claim_id", "CLM-2025-001", "patient_id", "1052", "insurer_id", "INS-CHA-001",
				"created_date", NOW, "outcome", "complete", "payment_type_code", "payment", "payment_amount", new BigDecimal("220")),
				List.of(Row.of("item_sequence", 11, "adjudication_category", "submitted", "amount", new BigDecimal("100")),
						Row.of("item_sequence", 11, "adjudication_category", "benefit", "amount", new BigDecimal("90"))),
				List.of(Row.of("total_category", "submitted", "total_amount", new BigDecimal("250")),
						Row.of("total_category", "benefit", "total_amount", new BigDecimal("220"))),
				List.of(), List.of(), Map.of(11, 2));
		assertEquals(1, s.getItem().size());
		assertEquals(2, s.getItemFirstRep().getItemSequence());
		assertEquals("complete", s.getPayment().getType().getCodingFirstRep().getCode());
		assertValid(s);
	}

	@Test
	void observationKeepsZeroValues() {
		var o = PayerRowMapper.observation(Row.of("observation_id", "1054", "status", "final", "observation_code", "8867-4",
				"observation_display", "Heart rate", "subject_reference", "Patient/1051", "value_quantity", BigDecimal.ZERO,
				"value_unit", "/min", "effective_datetime", NOW));
		assertEquals(0, o.getValueQuantity().getValue().signum());
		assertValid(o);
	}
}
