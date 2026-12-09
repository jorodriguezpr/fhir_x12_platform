// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.claims;

import java.math.BigDecimal;
import java.util.List;

import com.jose.hippa.x12.X12Dates;
import com.jose.hippa.x12.X12Party;
import com.jose.hippa.x12.X12Segment;

/**
 * A 276 claim status inquiry (005010X212): payer (2100A), information receiver (2100B), service providers
 * (2100C), and under each provider the subscribers (2000D) and dependents (2000E) with their claim
 * status tracking loops (2200D/E) and service lines (2210D/E).
 */
public record Inquiry276(X12Segment bht, Level payer, Level receiver, List<Provider> providers) {

    public record Level(String hlId, X12Party party) {}

    public record Provider(String hlId, String parentHlId, X12Party party, List<Person> subscribers) {}

    /**
     * @param dobRaw      DMG02 as sent ("" when absent)
     * @param claims      claim status tracking loops of this person
     * @param dependents  2000E levels under a subscriber
     */
    public record Person(String hlId, String parentHlId, X12Party party, String dobRaw, String gender,
                         List<ClaimQuery> claims, List<Person> dependents) {}

    /**
     * One claim the provider asks about (2200D/E).
     *
     * @param trace     TRN segment (TRN02 is echoed in the 277)
     * @param refs      REF segments (1K payer claim number, EJ patient control number, D9 clearinghouse
     *                  trace, BLT bill type, XZ prescription number, 6P group number)
     * @param charge    AMT*T3 total claim charge, null when not sent
     * @param service   DTP*472 claim service date(s), null when not sent
     * @param lines     service lines asked about
     */
    public record ClaimQuery(X12Segment trace, List<X12Segment> refs, BigDecimal charge, X12Dates.Range service,
                             List<LineQuery> lines) {

        public String ref(String qualifier) {
            return refs.stream().filter(r -> r.element(1).equals(qualifier)).map(r -> r.element(2)).findFirst().orElse("");
        }

        public String traceNumber() {
            return trace.element(2);
        }
    }

    /** A service line (2210D/E): SVC01 composite (qualifier:code:modifiers), SVC02 charge, REF*FJ, DTP*472. */
    public record LineQuery(X12Segment svc, String lineControlNumber, X12Dates.Range service) {

        public String qualifier() {
            return svc.component(1, 1);
        }

        public String code() {
            return svc.component(1, 2);
        }

        public BigDecimal charge() {
            String v = svc.element(2);
            return v.isBlank() ? null : new BigDecimal(v);
        }
    }
}
