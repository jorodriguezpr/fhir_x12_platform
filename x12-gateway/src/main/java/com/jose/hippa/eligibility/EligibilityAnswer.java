// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.eligibility;

import java.util.List;

import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;

/**
 * What the payer found for one 270 inquiry: the payer, and per subscriber (or dependent) either the
 * reject reasons (AAA03 codes) or the member, coverage and FHIR eligibility response.
 */
public record EligibilityAnswer(Inquiry270 inquiry, Organization payer, String payerReject, List<PersonAnswer> people) {

    /**
     * @param request     the person as asked
     * @param rejects     AAA03 reject reason codes in output order (empty when the person was found)
     * @param patient     the member (null when rejected)
     * @param coverage    the member's coverage (null when rejected)
     * @param memberId    the member id to return in NM109
     * @param eligibility the FHIR answer (null when rejected)
     * @param dependents  answers for the dependents asked under this subscriber
     */
    public record PersonAnswer(Inquiry270.Person request, List<String> rejects, Patient patient, Coverage coverage,
                               String memberId, CoverageEligibilityResponse eligibility, List<PersonAnswer> dependents) {

        public boolean found() {
            return rejects.isEmpty() && patient != null;
        }
    }
}
