// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads an X12 interchange and checks its envelopes: ISA/IEA, GS/GE and ST/SE counts and control numbers.
 * Problems are recorded as {@link X12Issue}s (they become a TA1 or a 999); only text that cannot be read as
 * an interchange at all throws {@link X12SyntaxException}.
 */
public final class X12Reader {

    private X12Reader() {}

    public static X12Interchange read(String payload) {
        if (payload == null) {
            throw new X12SyntaxException("No X12 payload");
        }
        String text = stripBom(payload).strip();
        if (!text.startsWith("ISA") || text.length() < 106) {
            throw new X12SyntaxException("The payload does not start with an ISA segment");
        }
        X12Delimiters delimiters = delimiters(text);

        List<String> raw = new ArrayList<>();
        for (String s : text.split(java.util.regex.Pattern.quote(String.valueOf(delimiters.segment())))) {
            String seg = s.strip();
            if (!seg.isEmpty()) {
                raw.add(seg);
            }
        }

        X12Segment isa = parse(raw.get(0), delimiters, 0, true);
        X12Interchange interchange = new X12Interchange(isa, delimiters);
        checkIsa(interchange, isa);

        X12Interchange.Group group = null;
        X12Interchange.Transaction tx = null;
        int position = 0;
        X12Segment iea = null;

        for (int i = 1; i < raw.size(); i++) {
            String id = segmentId(raw.get(i), delimiters);
            switch (id) {
                case "GS" -> {
                    if (group != null) {
                        interchange.issues().add(X12Issue.interchange("022", "GS without a GE before it"));
                    }
                    group = new X12Interchange.Group(parse(raw.get(i), delimiters, 0, false));
                    interchange.groups().add(group);
                }
                case "ST" -> {
                    if (group == null) {
                        interchange.issues().add(X12Issue.interchange("022", "ST outside a functional group"));
                        group = new X12Interchange.Group(new X12Segment("GS", List.of(), 0));
                        interchange.groups().add(group);
                    }
                    if (tx != null) {
                        tx.issues().add(X12Issue.transaction("2", "Transaction set trailer (SE) missing"));
                    }
                    position = 1;
                    tx = new X12Interchange.Transaction(parse(raw.get(i), delimiters, position, false));
                    group.transactions().add(tx);
                }
                case "SE" -> {
                    if (tx == null) {
                        if (group != null) {
                            group.issues().add(X12Issue.group("6", "SE without ST"));
                        }
                        continue;
                    }
                    position++;
                    X12Segment se = parse(raw.get(i), delimiters, position, false);
                    tx.se(se);
                    checkSe(tx, se, position);
                    tx = null;
                }
                case "GE" -> {
                    if (tx != null) {
                        tx.issues().add(X12Issue.transaction("2", "Transaction set trailer (SE) missing"));
                        tx = null;
                    }
                    if (group == null) {
                        interchange.issues().add(X12Issue.interchange("022", "GE without GS"));
                        continue;
                    }
                    checkGe(group, parse(raw.get(i), delimiters, 0, false));
                    group = null;
                }
                case "IEA" -> {
                    if (group != null) {
                        group.issues().add(X12Issue.group("3", "Functional group trailer (GE) missing"));
                        group = null;
                    }
                    iea = parse(raw.get(i), delimiters, 0, false);
                }
                default -> {
                    if (tx == null) {
                        interchange.issues().add(X12Issue.interchange("022", "Segment " + id + " outside a transaction set"));
                        continue;
                    }
                    position++;
                    tx.segments().add(parse(raw.get(i), delimiters, position, false));
                }
            }
        }
        if (tx != null) {
            tx.issues().add(X12Issue.transaction("2", "Transaction set trailer (SE) missing"));
        }
        if (group != null) {
            group.issues().add(X12Issue.group("3", "Functional group trailer (GE) missing"));
        }
        checkIea(interchange, iea);
        return interchange;
    }

    /** Element separator = 4th character; the 16th element separator is followed by ISA16 and the terminator. */
    static X12Delimiters delimiters(String text) {
        char element = text.charAt(3);
        int seen = 0;
        for (int i = 3; i < text.length(); i++) {
            if (text.charAt(i) == element && ++seen == 16) {
                if (i + 2 >= text.length()) {
                    break;
                }
                char component = text.charAt(i + 1);
                char segment = text.charAt(i + 2);
                String[] isa = text.substring(0, i + 1).split(java.util.regex.Pattern.quote(String.valueOf(element)), -1);
                char repetition = isa.length > 11 && isa[11].length() == 1 ? isa[11].charAt(0) : '^';
                return new X12Delimiters(element, component, repetition, segment);
            }
        }
        throw new X12SyntaxException("The ISA segment is incomplete");
    }

    private static X12Segment parse(String text, X12Delimiters d, int position, boolean isa) {
        String[] parts = text.split(java.util.regex.Pattern.quote(String.valueOf(d.element())), -1);
        List<List<String>> elements = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            if (isa || parts[i].indexOf(d.component()) < 0) {
                elements.add(List.of(parts[i]));
            } else {
                elements.add(Arrays.asList(parts[i].split(java.util.regex.Pattern.quote(String.valueOf(d.component())), -1)));
            }
        }
        // trailing empty elements carry no data
        while (!elements.isEmpty() && String.join("", elements.get(elements.size() - 1)).isEmpty()) {
            elements.remove(elements.size() - 1);
        }
        return new X12Segment(parts[0].strip(), List.copyOf(elements), position);
    }

    private static String segmentId(String raw, X12Delimiters d) {
        int i = raw.indexOf(d.element());
        return (i < 0 ? raw : raw.substring(0, i)).strip();
    }

    private static void checkIsa(X12Interchange ic, X12Segment isa) {
        if (isa.elements().size() != 16) {
            ic.issues().add(X12Issue.interchange("024", "ISA must have 16 elements"));
            return;
        }
        if (!isa.element(9).matches("\\d{6}") || !isa.element(10).matches("\\d{4}")) {
            ic.issues().add(X12Issue.interchange("014", "Invalid interchange date or time"));
        }
        if (!isa.element(13).matches("\\d{9}")) {
            ic.issues().add(X12Issue.interchange("018", "Invalid interchange control number"));
        }
        if (!"00501".equals(isa.element(12))) {
            ic.issues().add(X12Issue.interchange("017", "Unsupported interchange version"));
        }
        if (!isa.element(15).matches("[PT]")) {
            ic.issues().add(X12Issue.interchange("020", "Invalid test indicator"));
        }
    }

    private static void checkSe(X12Interchange.Transaction tx, X12Segment se, int position) {
        if (!se.element(2).equals(tx.controlNumber())) {
            tx.issues().add(X12Issue.transaction("3", "ST and SE control numbers differ"));
        }
        if (!se.element(1).equals(String.valueOf(position))) {
            tx.issues().add(X12Issue.transaction("4", "SE segment count does not match the number of segments"));
        }
    }

    private static void checkGe(X12Interchange.Group group, X12Segment ge) {
        if (!ge.element(2).equals(group.controlNumber())) {
            group.issues().add(X12Issue.group("4", "GS and GE control numbers differ"));
        }
        if (!ge.element(1).equals(String.valueOf(group.transactions().size()))) {
            group.issues().add(X12Issue.group("5", "GE transaction count does not match"));
        }
    }

    private static void checkIea(X12Interchange ic, X12Segment iea) {
        if (iea == null) {
            ic.issues().add(X12Issue.interchange("023", "Interchange trailer (IEA) missing"));
            return;
        }
        if (!iea.element(2).equals(ic.isa().element(13))) {
            ic.issues().add(X12Issue.interchange("001", "ISA and IEA control numbers differ"));
        }
        if (!iea.element(1).equals(String.valueOf(ic.groups().size()))) {
            ic.issues().add(X12Issue.interchange("021", "IEA group count does not match"));
        }
    }

    private static String stripBom(String s) {
        return !s.isEmpty() && s.charAt(0) == '﻿' ? s.substring(1) : s;
    }
}
