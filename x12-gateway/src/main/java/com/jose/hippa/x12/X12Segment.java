// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.util.List;

/**
 * One X12 segment: its id (e.g. {@code NM1}) and its elements. Element positions are 1-based as in the
 * implementation guides ({@code NM109} is {@code element(9)}); each element is a list of components
 * (a simple element has one component).
 *
 * @param id       segment id
 * @param elements elements 1..n, each a list of its components
 * @param position 1-based position of the segment in its transaction set (ST = 1), or 0 for envelope segments
 */
public record X12Segment(String id, List<List<String>> elements, int position) {

    /** Element n (1-based) as text, components joined by ':'; "" when absent. */
    public String element(int n) {
        if (n < 1 || n > elements.size()) {
            return "";
        }
        return String.join(":", elements.get(n - 1));
    }

    /** Component c (1-based) of element n; "" when absent. */
    public String component(int n, int c) {
        if (n < 1 || n > elements.size()) {
            return "";
        }
        List<String> comps = elements.get(n - 1);
        return c >= 1 && c <= comps.size() ? comps.get(c - 1) : "";
    }

    public boolean has(int n) {
        return !element(n).isBlank();
    }

    /** True for a segment with this id whose first element equals the qualifier (e.g. NM1 with "IL"). */
    public boolean is(String segmentId, String qualifier) {
        return id.equals(segmentId) && element(1).equals(qualifier);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(id);
        for (List<String> e : elements) {
            sb.append('*').append(String.join(":", e));
        }
        return sb.toString();
    }
}
