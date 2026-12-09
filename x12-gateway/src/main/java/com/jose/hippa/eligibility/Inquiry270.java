// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.eligibility;

import java.time.LocalDate;
import java.util.List;

import com.jose.hippa.x12.X12Dates;
import com.jose.hippa.x12.X12Party;
import com.jose.hippa.x12.X12Segment;

/**
 * A 270 eligibility inquiry (005010X279A1): information source (payer, 2100A), information receiver
 * (provider, 2100B) and the subscribers asked about (2000C), each optionally with dependents (2000D).
 */
public record Inquiry270(X12Segment bht, Level source, Level receiver, List<Person> subscribers) {

    /** An HL level and its NM1 entity. */
    public record Level(String hlId, X12Party party) {}

    /**
     * A subscriber (HL 22) or dependent (HL 23) with what the provider sent about them.
     *
     * @param hlId         HL01
     * @param parentHlId   HL02
     * @param party        2100C/D NM1
     * @param traces       TRN segments (echoed back as TRN*2)
     * @param refs         REF segments (REF*EJ patient account number is echoed back)
     * @param dobRaw       DMG02 as sent (empty when no DMG), {@code dob} when it is a valid date
     * @param gender       DMG03
     * @param service      DTP*291 date (or range) of service; null = today
     * @param serviceTypes EQ01 service type codes (repetitions included); empty = 30
     * @param dependents   2000D levels under this subscriber
     */
    public record Person(String hlId, String parentHlId, X12Party party, List<X12Segment> traces, List<X12Segment> refs,
                         String dobRaw, LocalDate dob, String gender, X12Dates.Range service, List<String> serviceTypes,
                         List<Person> dependents) {

        public boolean hasDob() {
            return dobRaw != null && !dobRaw.isBlank();
        }

        public String ref(String qualifier) {
            return refs.stream().filter(r -> r.element(1).equals(qualifier)).map(r -> r.element(2)).findFirst().orElse("");
        }
    }
}
