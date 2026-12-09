// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

/**
 * An NM1 entity: NM101 entity code (PR payer, 1P provider, IL insured/subscriber, QC/03 patient/dependent),
 * NM102 type (1 person, 2 non-person), names, NM108 id qualifier and NM109 id.
 */
public record X12Party(String entityCode, String entityType, String lastOrOrganization, String first, String middle,
                       String suffix, String idQualifier, String id, X12Segment segment) {

    public static X12Party of(X12Segment nm1) {
        return new X12Party(nm1.element(1), nm1.element(2), nm1.element(3).strip(), nm1.element(4).strip(),
                nm1.element(5).strip(), nm1.element(7).strip(), nm1.element(8), nm1.element(9).strip(), nm1);
    }

    public boolean hasId() {
        return !id.isBlank();
    }
}
