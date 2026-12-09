// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.util.ArrayList;
import java.util.List;

/**
 * A parsed interchange (ISA ... IEA) with its functional groups and transaction sets, plus every
 * syntax problem found while reading it.
 */
public final class X12Interchange {

    /** ISA segment (fixed-width fields are kept as sent, including padding). */
    private final X12Segment isa;
    private final X12Delimiters delimiters;
    private final List<Group> groups = new ArrayList<>();
    private final List<X12Issue> issues = new ArrayList<>();

    X12Interchange(X12Segment isa, X12Delimiters delimiters) {
        this.isa = isa;
        this.delimiters = delimiters;
    }

    public X12Segment isa() {
        return isa;
    }

    public X12Delimiters delimiters() {
        return delimiters;
    }

    public List<Group> groups() {
        return groups;
    }

    public List<X12Issue> issues() {
        return issues;
    }

    /** ISA05/ISA06 sender qualifier and id, trimmed. */
    public String senderQualifier() {
        return isa.element(5).trim();
    }

    public String senderId() {
        return isa.element(6).trim();
    }

    public String receiverQualifier() {
        return isa.element(7).trim();
    }

    public String receiverId() {
        return isa.element(8).trim();
    }

    public String controlNumber() {
        return isa.element(13).trim();
    }

    /** ISA15: P (production) or T (test). */
    public String usage() {
        return isa.element(15).trim();
    }

    /** True when an interchange-level (ISA/IEA) error was found; such an interchange is answered with a TA1. */
    public boolean hasInterchangeErrors() {
        return issues.stream().anyMatch(i -> i.level() == X12Issue.Level.INTERCHANGE);
    }

    /** A functional group (GS ... GE). */
    public static final class Group {
        private final X12Segment gs;
        private final List<Transaction> transactions = new ArrayList<>();
        private final List<X12Issue> issues = new ArrayList<>();

        Group(X12Segment gs) {
            this.gs = gs;
        }

        public X12Segment gs() {
            return gs;
        }

        public List<Transaction> transactions() {
            return transactions;
        }

        public List<X12Issue> issues() {
            return issues;
        }

        /** GS01, e.g. HS (270), HR (276). */
        public String functionalId() {
            return gs.element(1);
        }

        public String senderCode() {
            return gs.element(2);
        }

        public String receiverCode() {
            return gs.element(3);
        }

        public String controlNumber() {
            return gs.element(6);
        }

        /** GS08, e.g. 005010X279A1. */
        public String version() {
            return gs.element(8);
        }
    }

    /** A transaction set (ST ... SE). {@link #segments()} holds the segments between ST and SE. */
    public static final class Transaction {
        private final X12Segment st;
        private final List<X12Segment> segments = new ArrayList<>();
        private final List<X12Issue> issues = new ArrayList<>();
        private X12Segment se;

        Transaction(X12Segment st) {
            this.st = st;
        }

        public X12Segment st() {
            return st;
        }

        public X12Segment se() {
            return se;
        }

        void se(X12Segment se) {
            this.se = se;
        }

        public List<X12Segment> segments() {
            return segments;
        }

        public List<X12Issue> issues() {
            return issues;
        }

        /** ST01, e.g. 270. */
        public String code() {
            return st.element(1);
        }

        public String controlNumber() {
            return st.element(2);
        }

        /** ST03, e.g. 005010X279A1. */
        public String implementation() {
            return st.element(3);
        }
    }
}
