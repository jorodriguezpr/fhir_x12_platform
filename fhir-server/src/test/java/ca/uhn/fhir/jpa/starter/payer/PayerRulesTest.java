// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.SimpleQuantity;
import org.junit.jupiter.api.Test;

/** Eligibility and adjudication rules. */
class PayerRulesTest {

	private static final Date MARCH_2025 = new DateType("2025-03-15").getValue();

	private static Coverage coverage(String status, String start, String end) {
		Coverage c = new Coverage();
		c.setId("Coverage/c1");
		c.setStatus(Coverage.CoverageStatus.fromCode(status));
		c.setBeneficiary(new Reference("Patient/p1"));
		c.addPayor(new Reference("Organization/ins1"));
		c.setPeriod(new Period().setStartElement(new org.hl7.fhir.r4.model.DateTimeType(start))
				.setEndElement(new org.hl7.fhir.r4.model.DateTimeType(end)));
		return c;
	}

	private static Claim claim(Claim.Use use) {
		Claim c = new Claim();
		c.setId("Claim/k1");
		c.setStatus(Claim.ClaimStatus.ACTIVE);
		c.setType(PayerFhir.code(PayerFhir.CS_CLAIM_TYPE, "professional", null));
		c.setUse(use);
		c.setPatient(new Reference("Patient/p1"));
		c.setInsurer(new Reference("Organization/ins1"));
		c.setProvider(new Reference("Practitioner/d1"));
		c.setPriority(PayerFhir.code(PayerFhir.CS_PROCESS_PRIORITY, "normal", null));
		c.setCreated(MARCH_2025);
		c.setBillablePeriod(new Period().setStart(MARCH_2025));
		c.addInsurance().setSequence(1).setFocal(true).setCoverage(new Reference("Coverage/c1"));
		c.addItem().setSequence(1).setProductOrService(PayerFhir.service("99213", null)).setNet(new Money().setValue(150).setCurrency("USD"));
		c.addItem().setSequence(2).setProductOrService(PayerFhir.service("87880", null))
				.setUnitPrice(new Money().setValue(50).setCurrency("USD")).setQuantity(new SimpleQuantity().setValue(2));
		return c;
	}

	@Test
	void coverageRules() {
		assertTrue(CoverageRules.check(coverage("active", "2025-01-01", "2025-12-31"), "p1", "ins1", MARCH_2025).isEmpty());
		assertEquals("after-coverage-period",
				CoverageRules.check(coverage("active", "2024-01-01", "2024-12-31"), "p1", "ins1", MARCH_2025).get(0).code());
		assertEquals("coverage-not-active",
				CoverageRules.check(coverage("cancelled", "2025-01-01", "2025-12-31"), "p1", "ins1", MARCH_2025).get(0).code());
		assertEquals("payer-mismatch",
				CoverageRules.check(coverage("active", "2025-01-01", "2025-12-31"), "p1", "other", MARCH_2025).get(0).code());
		assertEquals("beneficiary-mismatch",
				CoverageRules.check(coverage("active", "2025-01-01", "2025-12-31"), "p2", "ins1", MARCH_2025).get(0).code());
		// the last day of the period still counts
		assertTrue(CoverageRules.check(coverage("active", "2025-01-01", "2025-03-15"), "p1", "ins1", MARCH_2025).isEmpty());
	}

	@Test
	void claimWithCopayAndCoinsurance() {
		Coverage cov = coverage("active", "2025-01-01", "2025-12-31");
		cov.addCostToBeneficiary().setType(PayerFhir.code(PayerFhir.CS_COPAY_TYPE, "copay", null))
				.setValue(new Money().setValue(30).setCurrency("USD"));
		cov.addCostToBeneficiary().setType(PayerFhir.code(PayerFhir.CS_COPAY_TYPE, "copaypct", null))
				.setValue(new SimpleQuantity().setValue(20).setUnit("%"));
		ClaimResponse r = ClaimAdjudicator.adjudicate(claim(Claim.Use.CLAIM), cov, MARCH_2025);
		assertEquals(ClaimResponse.RemittanceOutcome.COMPLETE, r.getOutcome());
		// submitted 150 + 100 = 250; copay 30; coinsurance 20% of (120 + 100) = 44; plan pays 176
		assertEquals(0, total(r, "submitted").compareTo(new BigDecimal("250")));
		assertEquals(0, total(r, "copay").compareTo(new BigDecimal("74")));
		assertEquals(0, total(r, "benefit").compareTo(new BigDecimal("176")));
		assertEquals(0, r.getPayment().getAmount().getValue().compareTo(new BigDecimal("176")));
		assertEquals(2, r.getItem().size());
		assertTrue(FhirR4Validation.errors(r).isEmpty(), String.join("\n", FhirR4Validation.errors(r)));
	}

	@Test
	void preauthorizationGetsReferenceNotPayment() {
		ClaimResponse r = ClaimAdjudicator.adjudicate(claim(Claim.Use.PREAUTHORIZATION),
				coverage("active", "2025-01-01", "2025-12-31"), MARCH_2025);
		assertNotNull(r.getPreAuthRef());
		assertFalse(r.hasPayment());
	}

	@Test
	void claimOutsideCoverageIsRejected() {
		ClaimResponse r = ClaimAdjudicator.adjudicate(claim(Claim.Use.CLAIM), coverage("active", "2024-01-01", "2024-12-31"), MARCH_2025);
		assertEquals(ClaimResponse.RemittanceOutcome.ERROR, r.getOutcome());
		assertFalse(r.hasPayment());
		assertEquals("after-coverage-period", r.getErrorFirstRep().getCode().getCodingFirstRep().getCode());
		assertTrue(FhirR4Validation.errors(r).isEmpty(), String.join("\n", FhirR4Validation.errors(r)));
	}

	@Test
	void eligibility() {
		CoverageEligibilityRequest q = new CoverageEligibilityRequest();
		q.setId("CoverageEligibilityRequest/q1");
		q.setStatus(CoverageEligibilityRequest.EligibilityRequestStatus.ACTIVE);
		q.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.VALIDATION);
		q.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.BENEFITS);
		q.setPatient(new Reference("Patient/p1"));
		q.setInsurer(new Reference("Organization/ins1"));
		q.setCreated(MARCH_2025);
		q.setServiced(new DateType("2025-03-15"));

		Coverage good = coverage("active", "2025-01-01", "2025-12-31");
		good.addCostToBeneficiary().setType(new CodeableConcept().addCoding(
				new org.hl7.fhir.r4.model.Coding(PayerFhir.CS_COPAY_TYPE, "copay", null))).setValue(new Money().setValue(30).setCurrency("USD"));
		CoverageEligibilityResponse ok = EligibilityEvaluator.evaluate(q, List.of(good), MARCH_2025);
		assertEquals(Enumerations.RemittanceOutcome.COMPLETE, ok.getOutcome());
		assertTrue(ok.getInsuranceFirstRep().getInforce());
		assertEquals(2, ok.getPurpose().size());
		assertTrue(FhirR4Validation.errors(ok).isEmpty(), String.join("\n", FhirR4Validation.errors(ok)));

		CoverageEligibilityResponse expired = EligibilityEvaluator.evaluate(q, List.of(coverage("active", "2024-01-01", "2024-12-31")), MARCH_2025);
		assertFalse(expired.getInsuranceFirstRep().getInforce());
		assertTrue(expired.getDisposition().startsWith("Not eligible"));

		CoverageEligibilityResponse none = EligibilityEvaluator.evaluate(q, List.of(), MARCH_2025);
		assertEquals("no-coverage", none.getErrorFirstRep().getCode().getCodingFirstRep().getCode());
		assertTrue(FhirR4Validation.errors(none).isEmpty(), String.join("\n", FhirR4Validation.errors(none)));
	}

	private static BigDecimal total(ClaimResponse r, String category) {
		return r.getTotal().stream().filter(t -> category.equals(t.getCategory().getCodingFirstRep().getCode()))
				.findFirst().orElseThrow().getAmount().getValue();
	}
}
