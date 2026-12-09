// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Text taken from the FHIR store (names, addresses) as X12 writes it: the X12 basic character set has
 * upper-case letters only, so accents are removed and letters upper-cased. FHIR keeps the natural casing.
 */
public final class X12Text {

    private X12Text() {}

    /** Upper-case, accents removed, repeated spaces collapsed; null stays null. */
    public static String basic(String s) {
        if (s == null) {
            return null;
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
}
