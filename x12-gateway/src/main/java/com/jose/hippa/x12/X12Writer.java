// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes one X12 interchange: a fixed-width ISA, GS, the transaction sets with correct SE segment counts,
 * GE and IEA with matching control numbers. Data is cleaned before it is written: delimiter characters
 * are replaced by spaces and trailing empty elements are dropped, so a value can never break the syntax.
 *
 * <pre>
 * X12Writer w = new X12Writer(X12Delimiters.STANDARD);
 * w.interchange("ZZ", "PAYER", "ZZ", "PROVIDER", "000000123", "T", now);
 * w.group("HB", "PAYER", "PROVIDER", "123", "005010X279A1", now);
 * w.transaction("271", "0001", "005010X279A1");
 * w.segment("BHT", "0022", "11", ...);
 * w.endTransaction(); w.endGroup();
 * String x12 = w.endInterchange();
 * </pre>
 */
public final class X12Writer {

    private static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern("yyMMdd");
    private static final DateTimeFormatter CCYYMMDD = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");

    private final X12Delimiters d;
    private final StringBuilder out = new StringBuilder();
    private String interchangeControl;
    private String groupControl;
    private String transactionControl;
    private int groups;
    private int transactions;
    private int segments;
    private boolean inTransaction;

    public X12Writer(X12Delimiters delimiters) {
        this.d = delimiters;
    }

    /** ISA with every field at its fixed width; the control number must be 9 digits. */
    public X12Writer interchange(String senderQualifier, String senderId, String receiverQualifier, String receiverId,
                                 String controlNumber, String usage, LocalDateTime when) {
        if (!controlNumber.matches("\\d{9}")) {
            throw new IllegalArgumentException("ISA13 must be 9 digits");
        }
        interchangeControl = controlNumber;
        groups = 0;
        String e = String.valueOf(d.element());
        out.append("ISA").append(e)
           .append("00").append(e).append(pad("", 10)).append(e)
           .append("00").append(e).append(pad("", 10)).append(e)
           .append(pad(clean(senderQualifier), 2)).append(e).append(pad(clean(senderId), 15)).append(e)
           .append(pad(clean(receiverQualifier), 2)).append(e).append(pad(clean(receiverId), 15)).append(e)
           .append(when.format(YYMMDD)).append(e).append(when.format(HHMM)).append(e)
           .append(d.repetition()).append(e).append("00501").append(e).append(controlNumber).append(e)
           .append('0').append(e).append("P".equals(usage) ? 'P' : 'T').append(e)
           .append(d.component()).append(d.segment());
        return this;
    }

    public X12Writer group(String functionalId, String senderCode, String receiverCode, String controlNumber,
                           String version, LocalDateTime when) {
        groupControl = controlNumber;
        transactions = 0;
        groups++;
        raw("GS", functionalId, senderCode, receiverCode, when.format(CCYYMMDD), when.format(HHMM), controlNumber, "X", version);
        return this;
    }

    public X12Writer transaction(String code, String controlNumber, String implementation) {
        transactionControl = controlNumber;
        transactions++;
        segments = 0;
        inTransaction = true;
        segment("ST", code, controlNumber, implementation);
        return this;
    }

    /**
     * One segment. Elements may be Strings, {@link #composite composites} or null (empty element);
     * trailing empty elements are not written.
     */
    public X12Writer segment(String id, Object... elements) {
        if (!inTransaction) {
            throw new IllegalStateException("Segment " + id + " outside a transaction set");
        }
        segments++;
        raw(id, elements);
        return this;
    }

    public X12Writer endTransaction() {
        segments++;
        raw("SE", String.valueOf(segments), transactionControl);
        inTransaction = false;
        return this;
    }

    public X12Writer endGroup() {
        raw("GE", String.valueOf(transactions), groupControl);
        return this;
    }

    public String endInterchange() {
        raw("IEA", String.valueOf(groups), interchangeControl);
        return out.toString();
    }

    /** The text written so far (used for a TA1, which has no functional group). */
    public String text() {
        return out.toString();
    }

    /** Number of segments written in the current transaction set so far (ST included). */
    public int segmentCount() {
        return segments;
    }

    /** A composite element (components joined with the component separator; trailing empty components dropped). */
    public Composite composite(String... components) {
        return new Composite(components);
    }

    public record Composite(String... components) {}

    private void raw(String id, Object... elements) {
        List<String> values = new ArrayList<>(elements.length);
        for (Object el : elements) {
            if (el instanceof Composite c) {
                List<String> comps = new ArrayList<>();
                for (String s : c.components()) {
                    comps.add(s == null ? "" : clean(s));
                }
                while (!comps.isEmpty() && comps.get(comps.size() - 1).isEmpty()) {
                    comps.remove(comps.size() - 1);
                }
                values.add(String.join(String.valueOf(d.component()), comps));
            } else {
                values.add(el == null ? "" : clean(el.toString()));
            }
        }
        while (!values.isEmpty() && values.get(values.size() - 1).isEmpty()) {
            values.remove(values.size() - 1);
        }
        out.append(id);
        for (String v : values) {
            out.append(d.element()).append(v);
        }
        out.append(d.segment());
    }

    /** Replaces delimiter and control characters with spaces and trims the value. */
    String clean(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean delimiter = c == d.element() || c == d.component() || c == d.repetition() || c == d.segment();
            sb.append(delimiter || c < ' ' ? ' ' : c);
        }
        return sb.toString().strip();
    }

    private static String pad(String s, int width) {
        String v = s.length() > width ? s.substring(0, width) : s;
        return v + " ".repeat(width - v.length());
    }
}
