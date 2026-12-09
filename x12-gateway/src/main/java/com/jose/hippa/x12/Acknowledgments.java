// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Builds the acknowledgments for a received interchange that cannot be processed:
 * a 999 (005010X231A1) for group / transaction / segment errors, a TA1 for interchange errors.
 * The response goes back to the sender, so ISA and GS sender and receiver are swapped.
 */
public final class Acknowledgments {

    public static final String VERSION_999 = "005010X231A1";

    private Acknowledgments() {}

    /** True when the interchange has an error a 999 must report (in a group, transaction or segment). */
    public static boolean needs999(X12Interchange ic) {
        return ic.groups().stream().anyMatch(g -> !g.issues().isEmpty()
                || g.transactions().stream().anyMatch(t -> !t.issues().isEmpty()));
    }

    /** 999 for every group of the interchange; transactions without issues are reported as accepted. */
    public static String build999(X12Interchange ic, String interchangeControl, LocalDateTime now) {
        X12Writer w = new X12Writer(X12Delimiters.STANDARD);
        w.interchange(ic.receiverQualifier(), ic.receiverId(), ic.senderQualifier(), ic.senderId(),
                interchangeControl, ic.usage(), now);
        int n = 0;
        for (X12Interchange.Group g : ic.groups()) {
            w.group("FA", g.receiverCode(), g.senderCode(), String.valueOf(n + 1), VERSION_999, now);
            w.transaction("999", String.format("%04d", ++n), VERSION_999);
            w.segment("AK1", g.functionalId(), g.controlNumber(), g.version());
            int accepted = 0;
            for (X12Interchange.Transaction t : g.transactions()) {
                w.segment("AK2", t.code(), t.controlNumber(), t.implementation());
                List<X12Issue> issues = t.issues();
                for (X12Issue i : issues) {
                    if (i.level() == X12Issue.Level.SEGMENT) {
                        w.segment("IK3", i.segmentId(), i.position() > 0 ? String.valueOf(i.position()) : null,
                                emptyToNull(i.loopId()), i.segmentCode());
                        if (i.element() > 0) {
                            w.segment("IK4", String.valueOf(i.element()), null, i.elementCode());
                        }
                    }
                }
                List<String> codes = issues.stream()
                        .map(i -> i.level() == X12Issue.Level.SEGMENT ? "5" : i.code())
                        .distinct().limit(5).toList();
                if (codes.isEmpty()) {
                    accepted++;
                    w.segment("IK5", "A");
                } else {
                    Object[] ik5 = new Object[1 + codes.size()];
                    ik5[0] = "R";
                    for (int c = 0; c < codes.size(); c++) {
                        ik5[c + 1] = codes.get(c);
                    }
                    w.segment("IK5", ik5);
                }
            }
            int total = g.transactions().size();
            String ak901 = accepted == total && g.issues().isEmpty() ? "A" : accepted == 0 ? "R" : "P";
            Object[] ak9 = new Object[4 + Math.min(5, g.issues().size())];
            ak9[0] = ak901;
            ak9[1] = String.valueOf(total);
            ak9[2] = String.valueOf(total);
            ak9[3] = String.valueOf(accepted);
            for (int k = 4; k < ak9.length; k++) {
                ak9[k] = g.issues().get(k - 4).code();
            }
            w.segment("AK9", ak9);
            w.endTransaction();
            w.endGroup();
        }
        return w.endInterchange();
    }

    /** TA1 rejecting the interchange (TA104 = R) with the first interchange error code (TA105). */
    public static String buildTa1(X12Interchange ic, String interchangeControl, LocalDateTime now) {
        String code = ic.issues().stream().filter(i -> i.level() == X12Issue.Level.INTERCHANGE)
                .map(X12Issue::code).findFirst().orElse("024");
        X12Segment isa = ic.isa();
        StringBuilder sb = new StringBuilder();
        X12Writer w = new X12Writer(X12Delimiters.STANDARD);
        String header = w.interchange(ic.receiverQualifier(), ic.receiverId(), ic.senderQualifier(), ic.senderId(),
                interchangeControl, ic.usage(), now).text();
        sb.append(header);
        sb.append("TA1*").append(digits(isa.element(13), 9)).append('*').append(digits(isa.element(9), 6)).append('*')
          .append(digits(isa.element(10), 4)).append("*R*").append(code).append('~');
        sb.append("IEA*0*").append(interchangeControl).append('~');
        return sb.toString();
    }

    private static String digits(String value, int width) {
        String v = value.trim().replaceAll("\\D", "");
        if (v.length() > width) {
            v = v.substring(v.length() - width);
        }
        return "0".repeat(width - v.length()) + v;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
