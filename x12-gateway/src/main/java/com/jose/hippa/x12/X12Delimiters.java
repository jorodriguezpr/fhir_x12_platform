// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

/**
 * Delimiters of an interchange. They are taken from the ISA segment of a request (ISA is fixed width:
 * the element separator is character 4, the repetition separator ISA11, the component separator ISA16 and
 * the segment terminator the character after it).
 */
public record X12Delimiters(char element, char component, char repetition, char segment) {

    /** The delimiters this service writes: * : ^ ~ (the CAQH CORE / HIPAA convention). */
    public static final X12Delimiters STANDARD = new X12Delimiters('*', ':', '^', '~');

    /** True when the text contains one of the delimiters (and so cannot be written as data). */
    public boolean collides(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == element || c == component || c == repetition || c == segment) {
                return true;
            }
        }
        return false;
    }
}
