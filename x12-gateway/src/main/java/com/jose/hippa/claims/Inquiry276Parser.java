// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.claims;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.jose.hippa.x12.HlNode;
import com.jose.hippa.x12.X12Dates;
import com.jose.hippa.x12.X12Interchange;
import com.jose.hippa.x12.X12Issue;
import com.jose.hippa.x12.X12Party;
import com.jose.hippa.x12.X12Segment;

/** Reads a 276 transaction set into an {@link Inquiry276}; problems go to the transaction's issues (999). */
public final class Inquiry276Parser {

    public static final String IMPLEMENTATION = "005010X212";

    private Inquiry276Parser() {}

    public static Optional<Inquiry276> parse(X12Interchange.Transaction tx) {
        List<X12Issue> issues = tx.issues();
        if (!"276".equals(tx.code()) || !IMPLEMENTATION.equals(tx.implementation())) {
            issues.add(X12Issue.transaction("1", "Transaction set not supported here: " + tx.code() + " " + tx.implementation()));
            return Optional.empty();
        }
        List<X12Segment> segs = tx.segments();
        X12Segment bht = segs.isEmpty() ? null : segs.get(0);
        if (bht == null || !bht.id().equals("BHT")) {
            issues.add(X12Issue.segment("BHT", 2, "", "3", "BHT missing"));
        } else if (!"0010".equals(bht.element(1)) || !"13".equals(bht.element(2))) {
            issues.add(X12Issue.element("BHT", bht.position(), "", "0010".equals(bht.element(1)) ? 2 : 1, "7", "Invalid BHT code"));
        }

        Inquiry276.Level payer = null;
        Inquiry276.Level receiver = null;
        List<Inquiry276.Provider> providers = new ArrayList<>();
        List<Inquiry276.Person> subscribers = new ArrayList<>();
        for (HlNode hl : HlNode.build(segs)) {
            switch (hl.levelCode()) {
                case "20" -> payer = new Inquiry276.Level(hl.id(), nm1(hl, "PR", "2100A", issues));
                case "21" -> receiver = new Inquiry276.Level(hl.id(), nm1(hl, "41", "2100B", issues));
                case "19" -> providers.add(new Inquiry276.Provider(hl.id(), hl.parentId(), nm1(hl, "1P", "2100C", issues), new ArrayList<>()));
                case "22" -> {
                    Inquiry276.Person s = person(hl, "IL", "2100D", issues);
                    subscribers.add(s);
                    providers.stream().filter(p -> p.hlId().equals(s.parentHlId())).findFirst()
                            .ifPresentOrElse(p -> p.subscribers().add(s),
                                    () -> issues.add(X12Issue.element("HL", hl.hl().position(), "2000D", 2, "7", "Parent provider level not found")));
                }
                case "23" -> {
                    Inquiry276.Person d = person(hl, "QC", "2100E", issues);
                    subscribers.stream().filter(s -> s.hlId().equals(d.parentHlId())).findFirst()
                            .ifPresentOrElse(s -> s.dependents().add(d),
                                    () -> issues.add(X12Issue.element("HL", hl.hl().position(), "2000E", 2, "7", "Parent subscriber level not found")));
                }
                default -> issues.add(X12Issue.element("HL", hl.hl().position(), "", 3, "7", "Unknown HL level code"));
            }
        }
        // a subscriber asks about their own claims unless the inquiry is for their dependents
        for (Inquiry276.Person s : subscribers) {
            List<Inquiry276.Person> asking = s.dependents().isEmpty() ? List.of(s) : s.dependents();
            for (Inquiry276.Person p : asking) {
                if (p.claims().isEmpty()) {
                    issues.add(X12Issue.segment("TRN", 0, s.dependents().isEmpty() ? "2200D" : "2200E", "3",
                            "Claim status tracking (TRN) missing"));
                }
            }
        }
        if (payer == null) {
            issues.add(X12Issue.segment("HL", 3, "2000A", "3", "Payer level missing"));
        }
        if (receiver == null) {
            issues.add(X12Issue.segment("HL", 0, "2000B", "3", "Information receiver level missing"));
        }
        if (providers.isEmpty()) {
            issues.add(X12Issue.segment("HL", 0, "2000C", "3", "Service provider level missing"));
        }
        return issues.isEmpty() ? Optional.of(new Inquiry276(bht, payer, receiver, providers)) : Optional.empty();
    }

    private static X12Party nm1(HlNode hl, String entity, String loop, List<X12Issue> issues) {
        Optional<X12Segment> n = hl.first("NM1");
        if (n.isEmpty()) {
            issues.add(X12Issue.segment("NM1", hl.hl().position() + 1, loop, "3", "Required " + loop + " NM1 missing"));
            return null;
        }
        if (!n.get().element(1).equals(entity)) {
            issues.add(X12Issue.element("NM1", n.get().position(), loop, 1, "7", "Invalid entity code for " + loop));
        }
        if (!n.get().has(9)) {
            issues.add(X12Issue.element("NM1", n.get().position(), loop, 9, "1", "Identifier required in " + loop));
        }
        return X12Party.of(n.get());
    }

    /** DMG and NM1 of the person, then claim loops (TRN ...) each with service lines (SVC ...). */
    private static Inquiry276.Person person(HlNode hl, String entity, String loop, List<X12Issue> issues) {
        X12Party party = null;
        String dob = "";
        String gender = "";
        List<Inquiry276.ClaimQuery> claims = new ArrayList<>();
        ClaimBuilder claim = null;
        LineBuilder line = null;
        for (X12Segment s : hl.segments()) {
            switch (s.id()) {
                case "DMG" -> {
                    dob = s.element(2);
                    gender = s.element(3);
                    if (X12Dates.parse(dob) == null) {
                        issues.add(X12Issue.element("DMG", s.position(), loop.replace("2100", "2000"), 2, "8", "Invalid date of birth"));
                    }
                }
                case "NM1" -> {
                    if (!s.element(1).equals(entity)) {
                        issues.add(X12Issue.element("NM1", s.position(), loop, 1, "7", "Invalid entity code for " + loop));
                    }
                    party = X12Party.of(s);
                }
                case "TRN" -> {
                    if (claim != null) {
                        claims.add(claim.build(line));
                    }
                    claim = new ClaimBuilder(s);
                    line = null;
                }
                case "SVC" -> {
                    if (claim == null) {
                        issues.add(X12Issue.segment("SVC", s.position(), loop, "2", "Service line outside a claim loop"));
                        continue;
                    }
                    if (line != null) {
                        claim.lines.add(line.build());
                    }
                    line = new LineBuilder(s);
                }
                case "REF" -> {
                    if (line != null && s.element(1).equals("FJ")) {
                        line.lineControl = s.element(2);
                    } else if (claim != null) {
                        claim.refs.add(s);
                    }
                }
                case "AMT" -> {
                    if (claim != null && s.element(1).equals("T3")) {
                        try {
                            claim.charge = new BigDecimal(s.element(2));
                        } catch (NumberFormatException e) {
                            issues.add(X12Issue.element("AMT", s.position(), "2200D", 2, "6", "Invalid amount"));
                        }
                    }
                }
                case "DTP" -> {
                    X12Dates.Range r = X12Dates.parse(s.element(2), s.element(3));
                    if (r == null) {
                        issues.add(X12Issue.element("DTP", s.position(), "2200D", 3, "8", "Invalid date"));
                    } else if (line != null) {
                        line.service = r;
                    } else if (claim != null) {
                        claim.service = r;
                    }
                }
                default -> { }
            }
        }
        if (claim != null) {
            claims.add(claim.build(line));
        }
        if (party == null) {
            issues.add(X12Issue.segment("NM1", hl.hl().position() + 1, loop, "3", "Required " + loop + " NM1 missing"));
        }
        return new Inquiry276.Person(hl.id(), hl.parentId(), party, dob, gender, claims, new ArrayList<>());
    }

    private static final class ClaimBuilder {
        final X12Segment trn;
        final List<X12Segment> refs = new ArrayList<>();
        final List<Inquiry276.LineQuery> lines = new ArrayList<>();
        BigDecimal charge;
        X12Dates.Range service;

        ClaimBuilder(X12Segment trn) {
            this.trn = trn;
        }

        Inquiry276.ClaimQuery build(LineBuilder openLine) {
            if (openLine != null) {
                lines.add(openLine.build());
            }
            return new Inquiry276.ClaimQuery(trn, List.copyOf(refs), charge, service, List.copyOf(lines));
        }
    }

    private static final class LineBuilder {
        final X12Segment svc;
        String lineControl = "";
        X12Dates.Range service;

        LineBuilder(X12Segment svc) {
            this.svc = svc;
        }

        Inquiry276.LineQuery build() {
            return new Inquiry276.LineQuery(svc, lineControl, service);
        }
    }
}
