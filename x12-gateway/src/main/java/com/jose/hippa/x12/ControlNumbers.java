// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

/**
 * Control numbers for the interchanges this service sends: 9 digits (ISA13), unique while the service runs
 * and very unlikely to repeat after a restart (seeded from the clock).
 */
@Component
public class ControlNumbers {

    private final AtomicLong next = new AtomicLong(System.currentTimeMillis() / 1000 % 900_000_000L);

    /** Next number, 1..999999999, as 9 digits. */
    public String next() {
        long n = next.updateAndGet(v -> v >= 999_999_999L ? 1 : v + 1);
        return String.format("%09d", n);
    }
}
