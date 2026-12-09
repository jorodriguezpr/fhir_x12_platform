// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * One HL level of a transaction set (HL01 id, HL02 parent, HL03 level code: 20 information source, 21 receiver,
 * 19 provider, 22 subscriber, 23 dependent) with the segments that follow its HL segment up to the next HL.
 */
public final class HlNode {

    private final X12Segment hl;
    private final List<X12Segment> segments = new ArrayList<>();
    private final List<HlNode> children = new ArrayList<>();
    private HlNode parent;

    HlNode(X12Segment hl) {
        this.hl = hl;
    }

    public X12Segment hl() {
        return hl;
    }

    public String id() {
        return hl.element(1);
    }

    public String parentId() {
        return hl.element(2);
    }

    public String levelCode() {
        return hl.element(3);
    }

    public HlNode parent() {
        return parent;
    }

    public List<HlNode> children() {
        return children;
    }

    public List<X12Segment> segments() {
        return segments;
    }

    /** First segment with this id. */
    public Optional<X12Segment> first(String id) {
        return segments.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    /** First segment with this id and qualifier in element 1 (e.g. NM1 / IL). */
    public Optional<X12Segment> first(String id, String qualifier) {
        return segments.stream().filter(s -> s.is(id, qualifier)).findFirst();
    }

    public List<X12Segment> all(String id) {
        return segments.stream().filter(s -> s.id().equals(id)).toList();
    }

    /**
     * Splits the transaction's segments into HL levels. Segments before the first HL (BHT) are not part of
     * any level. Children are attached to their parent by HL02.
     */
    public static List<HlNode> build(List<X12Segment> transactionSegments) {
        List<HlNode> all = new ArrayList<>();
        HlNode current = null;
        for (X12Segment s : transactionSegments) {
            if (s.id().equals("HL")) {
                current = new HlNode(s);
                for (int i = all.size() - 1; i >= 0; i--) {
                    if (all.get(i).id().equals(current.parentId())) {
                        current.parent = all.get(i);
                        all.get(i).children.add(current);
                        break;
                    }
                }
                all.add(current);
            } else if (current != null) {
                current.segments.add(s);
            }
        }
        return all;
    }
}
