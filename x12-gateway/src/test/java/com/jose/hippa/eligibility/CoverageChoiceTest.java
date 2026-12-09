// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.eligibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.junit.jupiter.api.Test;

/** A person with several coverages: the gateway answers with the one that fits the inquiry. */
class CoverageChoiceTest {

    private static Coverage coverage(String type, Coverage.CoverageStatus status) {
        Coverage c = new Coverage().setStatus(status);
        if (type != null) {
            c.setType(new CodeableConcept(new Coding("urn:payerdb:codes", type, type + " coverage")));
        }
        return c;
    }

    @Test
    void medicalInquiryGetsTheMedicalCoverage() {
        Coverage dental = coverage("dental", Coverage.CoverageStatus.ACTIVE);
        Coverage medical = coverage("medical", Coverage.CoverageStatus.ACTIVE);
        assertSame(medical, EligibilityService.preferred(List.of(dental, medical), List.of("30")));
        assertSame(medical, EligibilityService.preferred(List.of(dental, medical), List.of()));
    }

    @Test
    void dentalInquiryGetsTheDentalCoverage() {
        Coverage medical = coverage("medical", Coverage.CoverageStatus.ACTIVE);
        Coverage dental = coverage("dental", Coverage.CoverageStatus.ACTIVE);
        assertSame(dental, EligibilityService.preferred(List.of(medical, dental), List.of("35")));
    }

    @Test
    void activeCoverageComesFirst() {
        Coverage oldMedical = coverage("medical", Coverage.CoverageStatus.CANCELLED);
        Coverage dental = coverage("dental", Coverage.CoverageStatus.ACTIVE);
        assertSame(dental, EligibilityService.preferred(List.of(oldMedical, dental), List.of("30")));
    }

    @Test
    void withoutTypesTheFirstIsKept() {
        Coverage a = coverage(null, Coverage.CoverageStatus.ACTIVE);
        Coverage b = coverage(null, Coverage.CoverageStatus.ACTIVE);
        assertSame(a, EligibilityService.preferred(List.of(a, b), List.of("30")));
        assertEquals("medical", EligibilityService.kindOf(a));
        assertEquals("vision", EligibilityService.kindOfServices(List.of("AL")));
        assertEquals("pharmacy", EligibilityService.kindOfServices(List.of("30", "88")));
    }
}
