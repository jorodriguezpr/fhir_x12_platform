// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/** CCYYMMDD dates (format qualifier D8) and ranges CCYYMMDD-CCYYMMDD (RD8). */
public final class X12Dates {

    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    private X12Dates() {}

    /** A date or date range; for a single date start == end. */
    public record Range(LocalDate start, LocalDate end) {
        public boolean single() {
            return start.equals(end);
        }

        public boolean overlaps(LocalDate from, LocalDate to) {
            LocalDate f = from == null ? to : from;
            LocalDate t = to == null ? from : to;
            if (f == null) {
                return false;
            }
            return !t.isBefore(start) && !f.isAfter(end);
        }
    }

    /** Parses CCYYMMDD; null when blank or invalid. */
    public static LocalDate parse(String d8) {
        if (d8 == null || !d8.matches("\\d{8}")) {
            return null;
        }
        try {
            return LocalDate.parse(d8, D8);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Parses a DTP value with its format qualifier (D8 or RD8); null when invalid. */
    public static Range parse(String qualifier, String value) {
        if ("D8".equals(qualifier)) {
            LocalDate d = parse(value);
            return d == null ? null : new Range(d, d);
        }
        if ("RD8".equals(qualifier) && value != null && value.matches("\\d{8}-\\d{8}")) {
            LocalDate a = parse(value.substring(0, 8));
            LocalDate b = parse(value.substring(9));
            return a == null || b == null || b.isBefore(a) ? null : new Range(a, b);
        }
        return null;
    }

    public static String format(LocalDate date) {
        return date == null ? null : date.format(D8);
    }

    /** DTP elements 2 and 3 for a range: D8 when start == end, otherwise RD8. */
    public static String[] dtp(LocalDate start, LocalDate end) {
        LocalDate e = end == null ? start : end;
        if (start.equals(e)) {
            return new String[] {"D8", format(start)};
        }
        return new String[] {"RD8", format(start) + "-" + format(e)};
    }
}
