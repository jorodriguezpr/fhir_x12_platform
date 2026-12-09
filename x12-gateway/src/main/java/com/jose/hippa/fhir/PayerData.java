// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.fhir;

import java.util.List;
import java.util.Optional;

import org.hl7.fhir.r4.model.AuditEvent;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Resource;

/**
 * Everything the X12 gateway reads from (or asks of) the FHIR server. All data lives in the FHIR store;
 * the gateway keeps none of its own.
 */
public interface PayerData {

    /** The insurance company with this identifier value (any of its identifier systems). */
    Optional<Organization> payer(String identifier);

    /** Practitioner or Organization with this NPI. */
    Optional<Resource> provider(String npi);

    /**
     * Coverages of this payer whose policy id ({@code Coverage.subscriberId}) or member id
     * ({@code Coverage.identifier}) equals {@code memberId}.
     */
    List<Coverage> coverages(String memberId, String payerReference);

    Patient patient(String reference);

    /** {@code CoverageEligibilityRequest/$submit}: the payer's eligibility answer (stored by the server). */
    CoverageEligibilityResponse submitEligibility(CoverageEligibilityRequest request);

    /** The patient's claims with this payer from this provider, each with its latest ClaimResponse (or null). */
    List<ClaimWithResponse> claims(String patientReference, String payerReference, String providerReference);

    /** Records an audit event (who asked what, never the payload). Failures are logged, not thrown. */
    void audit(AuditEvent event);

    record ClaimWithResponse(Claim claim, ClaimResponse response) {}
}
