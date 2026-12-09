// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import io.xlate.edi.stream.EDIInputFactory;
import io.xlate.edi.stream.EDIStreamEvent;
import io.xlate.edi.stream.EDIStreamReader;

/** Reads X12 with the independent StAEDI parser (envelope / control validation on) and returns its errors. */
public final class StaediCheck {

    private StaediCheck() {}

    public static List<String> errors(String x12) throws Exception {
        EDIInputFactory factory = EDIInputFactory.newFactory();
        List<String> errors = new ArrayList<>();
        try (EDIStreamReader r = factory.createEDIStreamReader(new ByteArrayInputStream(x12.getBytes(StandardCharsets.UTF_8)))) {
            while (r.hasNext()) {
                EDIStreamEvent e = r.next();
                if (e == EDIStreamEvent.SEGMENT_ERROR || e == EDIStreamEvent.ELEMENT_DATA_ERROR
                        || e == EDIStreamEvent.ELEMENT_OCCURRENCE_ERROR) {
                    errors.add(e + " " + r.getErrorType() + " at " + r.getLocation());
                }
            }
        }
        return errors;
    }
}
