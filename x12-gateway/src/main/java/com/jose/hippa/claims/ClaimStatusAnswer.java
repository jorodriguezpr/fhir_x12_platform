// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.claims;

import java.util.List;

import org.hl7.fhir.r4.model.Organization;

import com.jose.hippa.fhir.PayerData.ClaimWithResponse;

/** What the payer found for a 276: per provider, per subscriber / dependent, per claim asked about. */
public record ClaimStatusAnswer(Inquiry276 inquiry, Organization payer, List<ProviderAnswer> providers) {

    /** @param reject STC01 when the provider is not recognized (E0:24:1P), else null */
    public record ProviderAnswer(Inquiry276.Provider request, String reject, List<PersonAnswer> subscribers) {}

    /**
     * @param reject  STC01 when the subscriber (D0:26:IL) or dependent (D0:26:03) is not found, else null
     * @param patient the FHIR Patient reference of the person found (null when not found)
     */
    public record PersonAnswer(Inquiry276.Person request, String reject, String patient, List<ClaimAnswer> claims,
                               List<PersonAnswer> dependents) {}

    /**
     * @param notFound STC01 when no claim matches (D0:599 claim id not on file, D0:32 group number differs,
     *                 D0:35 no claim with these charges / dates), else null
     * @param matches  the matching claims with their latest ClaimResponse
     */
    public record ClaimAnswer(Inquiry276.ClaimQuery query, String notFound, List<ClaimWithResponse> matches) {}
}
