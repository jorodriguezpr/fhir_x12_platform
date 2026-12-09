// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.soap;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.jose.hippa.claims.ClaimStatusAnswer;
import com.jose.hippa.claims.ClaimStatusService;
import com.jose.hippa.claims.Inquiry276;
import com.jose.hippa.claims.Inquiry276Parser;
import com.jose.hippa.claims.Response277Writer;
import com.jose.hippa.eligibility.EligibilityAnswer;
import com.jose.hippa.eligibility.EligibilityService;
import com.jose.hippa.eligibility.Inquiry270;
import com.jose.hippa.eligibility.Inquiry270Parser;
import com.jose.hippa.eligibility.Response271Writer;
import com.jose.hippa.x12.Acknowledgments;
import com.jose.hippa.x12.ControlNumbers;
import com.jose.hippa.x12.X12Delimiters;
import com.jose.hippa.x12.X12Interchange;
import com.jose.hippa.x12.X12Reader;
import com.jose.hippa.x12.X12SyntaxException;
import com.jose.hippa.x12.X12Writer;

/**
 * Turns an X12 request payload into the X12 response payload: a TA1 for interchange errors, a 999 for
 * syntax / implementation errors, otherwise the 271 or 277 built from the FHIR store.
 */
@Service
public class X12Processor {

    private static final Logger log = LoggerFactory.getLogger(X12Processor.class);

    public static final String TYPE_270 = "X12_270_Request_005010X279A1";
    public static final String TYPE_271 = "X12_271_Response_005010X279A1";
    public static final String TYPE_276 = "X12_276_Request_005010X212";
    public static final String TYPE_277 = "X12_277_Response_005010X212";
    public static final String TYPE_999 = "X12_999_Response_005010X231A1";
    public static final String TYPE_TA1 = "X12_TA1_Response_00501X231A1";

    /** The result: CORE PayloadType and the X12 payload, plus the FHIR patients the answer is about (for the audit). */
    public record Result(String payloadType, String payload, List<String> patients) {}

    private final EligibilityService eligibility;
    private final ClaimStatusService claimStatus;
    private final ControlNumbers controlNumbers;

    public X12Processor(EligibilityService eligibility, ClaimStatusService claimStatus, ControlNumbers controlNumbers) {
        this.eligibility = eligibility;
        this.claimStatus = claimStatus;
        this.controlNumbers = controlNumbers;
    }

    public static boolean supported(String payloadType) {
        return TYPE_270.equals(payloadType) || TYPE_276.equals(payloadType);
    }

    public static String responseType(String requestType) {
        return TYPE_276.equals(requestType) ? TYPE_277 : TYPE_271;
    }

    public Result process(String payloadType, String payload) {
        LocalDateTime now = LocalDateTime.now();
        X12Interchange ic;
        try {
            ic = X12Reader.read(payload);
        } catch (X12SyntaxException e) {
            log.info("Unreadable X12 payload: {}", e.getMessage());
            return new Result(TYPE_TA1, unreadableTa1(now), List.of());
        }
        if (ic.hasInterchangeErrors()) {
            return new Result(TYPE_TA1, Acknowledgments.buildTa1(ic, controlNumbers.next(), now), List.of());
        }
        boolean is276 = TYPE_276.equals(payloadType);
        List<Inquiry270> inquiries270 = new ArrayList<>();
        List<Inquiry276> inquiries276 = new ArrayList<>();
        for (X12Interchange.Group g : ic.groups()) {
            for (X12Interchange.Transaction tx : g.transactions()) {
                if (is276) {
                    Inquiry276Parser.parse(tx).ifPresent(inquiries276::add);
                } else {
                    Inquiry270Parser.parse(tx).ifPresent(inquiries270::add);
                }
            }
        }
        if (ic.groups().isEmpty() || Acknowledgments.needs999(ic)) {
            return new Result(TYPE_999, Acknowledgments.build999(ic, controlNumbers.next(), now), List.of());
        }

        String interchange = controlNumbers.next();
        X12Writer w = new X12Writer(X12Delimiters.STANDARD);
        w.interchange(ic.receiverQualifier(), ic.receiverId(), ic.senderQualifier(), ic.senderId(), interchange, ic.usage(), now);
        X12Interchange.Group first = ic.groups().get(0);
        String groupControl = String.valueOf(Long.parseLong(interchange));
        List<String> patients = new ArrayList<>();
        int n = 0;
        if (is276) {
            w.group("HN", first.receiverCode(), first.senderCode(), groupControl, Response277Writer.IMPLEMENTATION, now);
            for (Inquiry276 q : inquiries276) {
                ClaimStatusAnswer a = claimStatus.answer(q);
                a.providers().forEach(pa -> pa.subscribers().forEach(sa -> collect(sa, patients)));
                Response277Writer.write(w, a, String.format("%04d", ++n), now);
            }
        } else {
            w.group("HB", first.receiverCode(), first.senderCode(), groupControl, Response271Writer.IMPLEMENTATION, now);
            for (Inquiry270 q : inquiries270) {
                EligibilityAnswer a = eligibility.answer(q);
                a.people().forEach(p -> collect(p, patients));
                Response271Writer.write(w, a, String.format("%04d", ++n), now);
            }
        }
        w.endGroup();
        return new Result(is276 ? TYPE_277 : TYPE_271, w.endInterchange(), patients);
    }

    private static void collect(ClaimStatusAnswer.PersonAnswer p, List<String> out) {
        Optional.ofNullable(p.patient()).ifPresent(out::add);
        p.dependents().forEach(d -> collect(d, out));
    }

    private static void collect(EligibilityAnswer.PersonAnswer p, List<String> out) {
        Optional.ofNullable(p.patient()).ifPresent(pt -> out.add(pt.getIdElement().toUnqualifiedVersionless().getValue()));
        p.dependents().forEach(d -> collect(d, out));
    }

    private String unreadableTa1(LocalDateTime now) {
        String ctl = controlNumbers.next();
        String isa = new X12Writer(X12Delimiters.STANDARD)
                .interchange("ZZ", "RECEIVER", "ZZ", "SENDER", ctl, "P", now).text();
        return isa + "TA1*000000000*000000*0000*R*024~IEA*0*" + ctl + "~";
    }
}
