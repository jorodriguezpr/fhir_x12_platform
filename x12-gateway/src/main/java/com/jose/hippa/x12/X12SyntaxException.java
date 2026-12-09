// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

/** The payload cannot be read as an X12 interchange at all (no usable ISA segment). */
public class X12SyntaxException extends RuntimeException {

    public X12SyntaxException(String message) {
        super(message);
    }
}
