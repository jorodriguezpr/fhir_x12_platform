// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.InsurancePlan;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Reference;
import org.junit.jupiter.api.Test;

/** Eligibility answers that use the coverage's InsurancePlan and the deductible already used. */
class EligibilityPlanTest {

	private static final Date SERVICE = new DateType("2025-03-15").getValue();

	private static Coverage coverage() {
		Coverage c = new Coverage();
		c.setId("Coverage/c1");
		c.setStatus(Coverage.CoverageStatus.ACTIVE);
		c.setBeneficiary(new Reference("Patient/p1"));
		c.addPayor(new Reference("Organization/ins1"));
		c.setPeriod(new Period().setStartElement(new DateTimeType("2011-01-01")));
		c.addCostToBeneficiary().setType(code(CS_COPAY_TYPE, "deductible", null))
				.setValue(new Money().setValue(new BigDecimal("500")).setCurrency("USD"));
		return c;
	}

	private static InsurancePlan plan() {
		InsurancePlan p = new InsurancePlan();
		InsurancePlan.InsurancePlanCoverageComponent cov = p.addCoverage().setType(code("urn:test", "medical", null));
		cov.addBenefit().setType(code(CS_X12_SERVICE_TYPE, "30", null));
		cov.addBenefit().setType(code(CS_X12_SERVICE_TYPE, "AI", null))
				.addLimit().setCode(code("https://x12.org/codes/time-period-qualifiers", "25", null));
		return p;
	}

	private static CoverageEligibilityRequest request(String... categories) {
		CoverageEligibilityRequest q = new CoverageEligibilityRequest();
		q.setId("CoverageEligibilityRequest/q1");
		q.setPatient(new Reference("Patient/p1"));
		q.setInsurer(new Reference("Organization/ins1"));
		q.setServiced(new DateType("2025-03-15"));
		for (String c : categories) {
			q.addItem().setCategory(code(CS_X12_SERVICE_TYPE, c, null));
		}
		return q;
	}

	private static List<CoverageEligibilityResponse.ItemsComponent> items(CoverageEligibilityRequest q, BigDecimal used) {
		BenefitLookup.Benefits b = new BenefitLookup.Benefits(Map.of("Coverage/c1", plan()),
				used == null ? Map.of() : Map.of("Coverage/c1", used));
		CoverageEligibilityResponse r = EligibilityEvaluator.evaluate(q, List.of(coverage()), b, SERVICE);
		assertTrue(r.getInsuranceFirstRep().getInforce());
		return r.getInsuranceFirstRep().getItem();
	}

	@Test
	void category30ListsCostsAndTheOtherPlanBenefits() {
		List<CoverageEligibilityResponse.ItemsComponent> items = items(request("30"), new BigDecimal("120"));
		assertEquals(2, items.size());
		CoverageEligibilityResponse.ItemsComponent first = items.get(0);
		assertEquals("30", first.getCategory().getCodingFirstRep().getCode());
		assertEquals("individual", first.getUnit().getCodingFirstRep().getCode());
		CoverageEligibilityResponse.BenefitComponent deductible = first.getBenefitFirstRep();
		assertEquals("deductible", deductible.getType().getCodingFirstRep().getCode());
		assertEquals(0, new BigDecimal("500").compareTo(deductible.getAllowedMoney().getValue()));
		assertEquals(0, new BigDecimal("120").compareTo(deductible.getUsedMoney().getValue()));
		assertEquals("AI", items.get(1).getCategory().getCodingFirstRep().getCode());
		assertEquals("25", items.get(1).getTerm().getCodingFirstRep().getCode());
		assertFalse(items.get(1).getExcluded());
	}

	@Test
	void categoryNotInThePlanIsExcluded() {
		List<CoverageEligibilityResponse.ItemsComponent> items = items(request("20"), null);
		assertEquals(1, items.size());
		assertEquals("20", items.get(0).getCategory().getCodingFirstRep().getCode());
		assertTrue(items.get(0).getExcluded());
	}

	@Test
	void categoryInThePlanIsCoveredWithItsTerm() {
		List<CoverageEligibilityResponse.ItemsComponent> items = items(request("AI"), null);
		assertEquals(1, items.size());
		assertFalse(items.get(0).getExcluded());
		assertEquals("25", items.get(0).getTerm().getCodingFirstRep().getCode());
	}

	@Test
	void withoutAPlanTheAnswerIsUnchanged() {
		CoverageEligibilityResponse r = EligibilityEvaluator.evaluate(request("30"), List.of(coverage()), SERVICE);
		assertEquals(1, r.getInsuranceFirstRep().getItem().size());
		assertNull(r.getInsuranceFirstRep().getItemFirstRep().getBenefitFirstRep().getUsedMoney().getValue());
	}
}
