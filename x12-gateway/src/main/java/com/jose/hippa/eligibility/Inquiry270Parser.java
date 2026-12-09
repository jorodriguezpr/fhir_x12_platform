// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.eligibility;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.jose.hippa.x12.HlNode;
import com.jose.hippa.x12.X12Dates;
import com.jose.hippa.x12.X12Interchange;
import com.jose.hippa.x12.X12Issue;
import com.jose.hippa.x12.X12Party;
import com.jose.hippa.x12.X12Segment;

/**
 * Reads a 270 transaction set into an {@link Inquiry270} and checks the parts of the implementation guide
 * the payer relies on. Every problem is added to the transaction's issues (IK3/IK4 of a 999); the caller
 * answers with a 999 when there is any.
 */
public final class Inquiry270Parser {

    public static final String IMPLEMENTATION = "005010X279A1";

    private Inquiry270Parser() {}

    /** @return the inquiry, or empty when the transaction has errors (they are in {@code tx.issues()}) */
    public static Optional<Inquiry270> parse(X12Interchange.Transaction tx) {
        List<X12Issue> issues = tx.issues();
        if (!"270".equals(tx.code()) || !IMPLEMENTATION.equals(tx.implementation())) {
            issues.add(X12Issue.transaction("1", "Transaction set not supported here: " + tx.code() + " " + tx.implementation()));
            return Optional.empty();
        }
        List<X12Segment> segs = tx.segments();
        X12Segment bht = segs.isEmpty() ? null : segs.get(0);
        if (bht == null || !bht.id().equals("BHT")) {
            issues.add(X12Issue.segment("BHT", 2, "", "3", "BHT missing"));
        } else if (!"0022".equals(bht.element(1)) || !bht.element(2).matches("01|13|36")) {
            issues.add(X12Issue.element("BHT", bht.position(), "", "0022".equals(bht.element(1)) ? 2 : 1, "7", "Invalid BHT code"));
        }

        List<HlNode> levels = HlNode.build(segs);
        Inquiry270.Level source = null;
        Inquiry270.Level receiver = null;
        List<Inquiry270.Person> subscribers = new ArrayList<>();
        for (HlNode hl : levels) {
            switch (hl.levelCode()) {
                case "20" -> source = level(hl, issues, "2100A", "PR", "2B", "36", "GP", "P5");
                case "21" -> receiver = level(hl, issues, "2100B", "1P", "2B", "36", "80", "FA", "GP", "P5", "PR");
                case "22" -> subscribers.add(person(hl, issues, "2100C", "IL"));
                case "23" -> {
                    Inquiry270.Person dep = person(hl, issues, "2100D", "03");
                    for (int i = 0; i < subscribers.size(); i++) {
                        Inquiry270.Person s = subscribers.get(i);
                        if (s.hlId().equals(dep.parentHlId())) {
                            s.dependents().add(dep);
                        }
                    }
                }
                default -> issues.add(X12Issue.element("HL", hl.hl().position(), "", 3, "7", "Unknown HL level code"));
            }
        }
        if (source == null) {
            issues.add(X12Issue.segment("HL", 3, "2000A", "3", "Information source level missing"));
        }
        if (receiver == null) {
            issues.add(X12Issue.segment("HL", 0, "2000B", "3", "Information receiver level missing"));
        }
        if (subscribers.isEmpty()) {
            issues.add(X12Issue.segment("HL", 0, "2000C", "3", "Subscriber level missing"));
        }
        return issues.isEmpty() ? Optional.of(new Inquiry270(bht, source, receiver, subscribers)) : Optional.empty();
    }

    private static Inquiry270.Level level(HlNode hl, List<X12Issue> issues, String loop, String... entityCodes) {
        Optional<X12Segment> nm1 = hl.first("NM1");
        int expectedAt = hl.hl().position() + 1;
        if (nm1.isEmpty()) {
            issues.add(X12Issue.segment("NM1", expectedAt, loop, "3", "Required " + loop + " NM1 missing"));
            return new Inquiry270.Level(hl.id(), null);
        }
        X12Segment n = nm1.get();
        if (!Arrays.asList(entityCodes).contains(n.element(1))) {
            issues.add(X12Issue.element("NM1", n.position(), loop, 1, "7", "Invalid entity code for " + loop));
        }
        checkNameAndId(n, loop, issues, true);
        return new Inquiry270.Level(hl.id(), X12Party.of(n));
    }

    private static Inquiry270.Person person(HlNode hl, List<X12Issue> issues, String loop, String entityCode) {
        Optional<X12Segment> nm1 = hl.first("NM1");
        X12Party party = null;
        if (nm1.isEmpty()) {
            issues.add(X12Issue.segment("NM1", hl.hl().position() + 1, loop, "3", "Required " + loop + " NM1 missing"));
        } else {
            X12Segment n = nm1.get();
            if (!n.element(1).equals(entityCode)) {
                issues.add(X12Issue.element("NM1", n.position(), loop, 1, "7", "Invalid entity code for " + loop));
            }
            if (!n.element(2).equals("1")) {
                issues.add(X12Issue.element("NM1", n.position(), loop, 2, n.has(2) ? "7" : "1", "Entity type must be 1"));
            }
            checkNameAndId(n, loop, issues, false);
            party = X12Party.of(n);
        }
        String dobRaw = "";
        String gender = "";
        Optional<X12Segment> dmg = hl.first("DMG");
        if (dmg.isPresent()) {
            X12Segment d = dmg.get();
            dobRaw = d.element(2);
            gender = d.element(3);
            if (!"D8".equals(d.element(1))) {
                issues.add(X12Issue.element("DMG", d.position(), loop, 1, "7", "DMG01 must be D8"));
            } else if (X12Dates.parse(dobRaw) == null) {
                issues.add(X12Issue.element("DMG", d.position(), loop, 2, "8", "Invalid date of birth"));
            }
        }
        X12Dates.Range service = null;
        for (X12Segment dtp : hl.all("DTP")) {
            if (dtp.element(1).equals("291")) {
                service = X12Dates.parse(dtp.element(2), dtp.element(3));
                if (service == null) {
                    issues.add(X12Issue.element("DTP", dtp.position(), loop, 3, "8", "Invalid date of service"));
                }
            }
        }
        List<String> serviceTypes = new ArrayList<>();
        for (X12Segment eq : hl.all("EQ")) {
            for (String code : eq.element(1).split("\\^")) {
                if (!code.isBlank()) {
                    serviceTypes.add(code.strip());
                }
            }
        }
        return new Inquiry270.Person(hl.id(), hl.parentId(), party, hl.all("TRN"), hl.all("REF"), dobRaw,
                X12Dates.parse(dobRaw), gender, service, serviceTypes, new ArrayList<>());
    }

    /** NM108/NM109 must come together; a non-person source/receiver needs a name or an id. */
    private static void checkNameAndId(X12Segment n, String loop, List<X12Issue> issues, boolean organization) {
        if (n.has(8) != n.has(9)) {
            issues.add(X12Issue.element("NM1", n.position(), loop, n.has(8) ? 9 : 8, "1", "NM108 and NM109 go together"));
        }
        if (organization && !n.has(3) && !n.has(9)) {
            issues.add(X12Issue.element("NM1", n.position(), loop, 3, "1", "Name or identifier required"));
        }
    }
}
