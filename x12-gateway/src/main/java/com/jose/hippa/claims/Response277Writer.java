// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Period;

import com.jose.hippa.fhir.PayerData.ClaimWithResponse;
import com.jose.hippa.fhir.X12Fhir;
import com.jose.hippa.x12.X12Dates;
import com.jose.hippa.x12.X12Party;
import com.jose.hippa.x12.X12Text;
import com.jose.hippa.x12.X12Writer;

/**
 * Writes the 277 claim status response (005010X212) for a {@link ClaimStatusAnswer}, echoing the inquiry's
 * HL structure and trace numbers.
 *
 * <p>Claim level (2200D/E): TRN*2, STC (STC01 status, STC02 status date, STC04 total charge, and for finalized
 * claims STC05 paid amount, STC06 adjudication date, STC08/09 payment date and check/EFT number), REF*1K payer
 * claim number, REF*BLT bill type, REF*EJ patient control number, REF*D9 (echoed when sent), DTP*472 service
 * dates. Line level (2220D/E): SVC, STC, REF*FJ, DTP*472. The X12 status comes from the
 * {@link X12Fhir#EXT_CLAIM_STATUS} extension of the ClaimResponse (or its item); without it, it is derived
 * from the ClaimResponse outcome.
 */
public final class Response277Writer {

    public static final String IMPLEMENTATION = "005010X212";
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");

    private Response277Writer() {}

    public static void write(X12Writer w, ClaimStatusAnswer answer, String controlNumber, LocalDateTime now) {
        Inquiry276 q = answer.inquiry();
        LocalDate today = now.toLocalDate();
        w.transaction("277", controlNumber, IMPLEMENTATION);
        w.segment("BHT", "0010", "08", q.bht().element(3), X12Dates.format(today), now.format(HHMM), "DG");

        w.segment("HL", q.payer().hlId(), null, "20", "1");
        X12Party pr = q.payer().party();
        String payerName = answer.payer() != null && answer.payer().hasName() ? X12Text.basic(answer.payer().getName()) : pr.lastOrOrganization();
        w.segment("NM1", "PR", "2", payerName, null, null, null, null, pr.idQualifier(), pr.id());

        w.segment("HL", q.receiver().hlId(), q.payer().hlId(), "21", "1");
        echo(w, q.receiver().party());

        for (ClaimStatusAnswer.ProviderAnswer p : answer.providers()) {
            boolean children = p.reject() == null && !p.subscribers().isEmpty();
            w.segment("HL", p.request().hlId(), p.request().parentHlId(), "19", children ? "1" : "0");
            echo(w, p.request().party());
            if (p.reject() != null) {
                List<Inquiry276.ClaimQuery> asked = p.request().subscribers().stream()
                        .flatMap(s -> s.dependents().isEmpty() ? s.claims().stream()
                                : s.dependents().stream().flatMap(d -> d.claims().stream())).toList();
                if (!asked.isEmpty()) {
                    trace(w, asked.get(0));
                }
                w.segment("STC", composite(w, p.reject()), X12Dates.format(today));
                continue;
            }
            for (ClaimStatusAnswer.PersonAnswer s : p.subscribers()) {
                person(w, s, p.request().hlId(), "22", today);
                for (ClaimStatusAnswer.PersonAnswer d : s.dependents()) {
                    person(w, d, s.request().hlId(), "23", today);
                }
            }
        }
        w.endTransaction();
    }

    private static void person(X12Writer w, ClaimStatusAnswer.PersonAnswer a, String parent, String level, LocalDate today) {
        w.segment("HL", a.request().hlId(), parent, level, a.dependents().isEmpty() ? "0" : "1");
        echo(w, a.request().party());
        if (a.reject() != null) {
            for (Inquiry276.ClaimQuery q : a.request().claims()) {
                trace(w, q);
                w.segment("STC", composite(w, a.reject()), X12Dates.format(statusDate(q, today)));
            }
            return;
        }
        for (ClaimStatusAnswer.ClaimAnswer c : a.claims()) {
            if (c.notFound() != null) {
                trace(w, c.query());
                w.segment("STC", composite(w, c.notFound()), X12Dates.format(statusDate(c.query(), today)));
                continue;
            }
            for (ClaimWithResponse match : c.matches()) {
                claim(w, c.query(), match, today);
            }
        }
    }

    private static void claim(X12Writer w, Inquiry276.ClaimQuery q, ClaimWithResponse cr, LocalDate today) {
        Claim claim = cr.claim();
        ClaimResponse resp = cr.response();
        trace(w, q);
        String status = status(resp, null);
        LocalDate statusDate = resp != null && resp.hasCreated() ? ClaimStatusService.toLocalDate(resp.getCreated()) : today;
        String charge = claim.hasTotal() ? amount(claim.getTotal().getValue()) : null;
        if (status.startsWith("F") && resp != null) {
            String paid = amount(paid(resp));
            String checkDate = resp.hasPayment() && resp.getPayment().hasDate()
                    ? X12Dates.format(ClaimStatusService.toLocalDate(resp.getPayment().getDate())) : null;
            String check = resp.hasPayment() && resp.getPayment().hasIdentifier() ? resp.getPayment().getIdentifier().getValue() : null;
            w.segment("STC", composite(w, status), X12Dates.format(statusDate), null, charge, paid,
                    X12Dates.format(statusDate), null, checkDate, check);
        } else {
            w.segment("STC", composite(w, status), X12Dates.format(statusDate), null, charge);
        }
        if (resp != null) {
            identifier(resp.getIdentifier(), X12Fhir.PAYER_CLAIM_CONTROL_NUMBER).ifPresent(v -> w.segment("REF", "1K", v));
        }
        String billType = ClaimStatusService.billType(claim);
        if (!billType.isBlank()) {
            w.segment("REF", "BLT", billType);
        }
        identifier(claim.getIdentifier(), X12Fhir.PATIENT_CONTROL_NUMBER).ifPresent(v -> w.segment("REF", "EJ", v));
        if (!q.ref("D9").isBlank()) {
            w.segment("REF", "D9", q.ref("D9"));
        }
        LocalDate start = ClaimStatusService.start(claim);
        if (start != null) {
            String[] dtp = X12Dates.dtp(start, ClaimStatusService.end(claim));
            w.segment("DTP", "472", dtp[0], dtp[1]);
        }
        for (Claim.ItemComponent item : claim.getItem()) {
            line(w, item, resp, status, statusDate);
        }
    }

    private static void line(X12Writer w, Claim.ItemComponent item, ClaimResponse resp, String claimStatus, LocalDate statusDate) {
        Coding code = item.getProductOrService().getCodingFirstRep();
        String[] svc01 = new String[2 + item.getModifier().size()];
        svc01[0] = X12Fhir.serviceQualifier(code.getSystem());
        svc01[1] = code.getCode();
        for (int i = 0; i < item.getModifier().size(); i++) {
            svc01[2 + i] = item.getModifier().get(i).getCodingFirstRep().getCode();
        }
        ClaimResponse.ItemComponent ri = null;
        if (resp != null) {
            for (ClaimResponse.ItemComponent x : resp.getItem()) {
                if (x.getItemSequence() == item.getSequence()) {
                    ri = x;
                }
            }
        }
        BigDecimal paid = BigDecimal.ZERO;
        if (ri != null) {
            for (ClaimResponse.AdjudicationComponent adj : ri.getAdjudication()) {
                if (adj.getCategory().getCoding().stream().anyMatch(c -> "benefit".equals(c.getCode())) && adj.hasAmount()) {
                    paid = adj.getAmount().getValue();
                }
            }
        }
        String units = item.hasQuantity() && item.getQuantity().hasValue() ? amount(item.getQuantity().getValue()) : null;
        w.segment("SVC", w.composite(svc01), item.hasNet() ? amount(item.getNet().getValue()) : "0", amount(paid),
                null, null, null, units);
        String lineStatus = ri != null ? status(null, ri) : null;
        w.segment("STC", composite(w, lineStatus != null ? lineStatus : claimStatus), X12Dates.format(statusDate));
        Extension lic = item.getExtensionByUrl(X12Fhir.EXT_LINE_ITEM_CONTROL_NUMBER);
        if (lic != null && lic.hasValue()) {
            w.segment("REF", "FJ", lic.getValue().primitiveValue());
        }
        LocalDate start = null;
        LocalDate end = null;
        if (item.hasServicedDateType()) {
            start = ClaimStatusService.toLocalDate(item.getServicedDateType().getValue());
        } else if (item.hasServicedPeriod()) {
            Period p = item.getServicedPeriod();
            start = p.hasStart() ? ClaimStatusService.toLocalDate(p.getStart()) : null;
            end = p.hasEnd() ? ClaimStatusService.toLocalDate(p.getEnd()) : null;
        }
        if (start != null) {
            String[] dtp = X12Dates.dtp(start, end);
            w.segment("DTP", "472", dtp[0], dtp[1]);
        }
    }

    /**
     * STC01 as "category:status[:entity]": from the x12-claim-status extension of the item (when given) or of the
     * ClaimResponse; otherwise derived from the outcome. Returns null for an item without the extension.
     */
    static String status(ClaimResponse resp, ClaimResponse.ItemComponent item) {
        Extension ext = item != null ? item.getExtensionByUrl(X12Fhir.EXT_CLAIM_STATUS)
                : resp != null ? resp.getExtensionByUrl(X12Fhir.EXT_CLAIM_STATUS) : null;
        if (ext != null) {
            String category = sub(ext, "category");
            String code = sub(ext, "status");
            String entity = sub(ext, "entity");
            if (category != null && code != null) {
                return category + ":" + code + (entity != null ? ":" + entity : "");
            }
        }
        if (item != null) {
            return null;
        }
        if (resp == null) {
            return "A1:20";
        }
        return switch (resp.getOutcome() == null ? ClaimResponse.RemittanceOutcome.QUEUED : resp.getOutcome()) {
            case QUEUED -> "P1:20";
            case ERROR -> "A3:21";
            default -> paid(resp).signum() > 0 ? "F1:1" : "F2:1";
        };
    }

    private static String sub(Extension ext, String url) {
        Extension e = ext.getExtensionByUrl(url);
        return e != null && e.getValue() instanceof Coding c && c.hasCode() ? c.getCode() : null;
    }

    private static BigDecimal paid(ClaimResponse resp) {
        if (resp.hasPayment() && resp.getPayment().hasAmount()) {
            return resp.getPayment().getAmount().getValue();
        }
        for (ClaimResponse.TotalComponent t : resp.getTotal()) {
            if (t.getCategory().getCoding().stream().anyMatch(c -> "benefit".equals(c.getCode()))) {
                Money m = t.getAmount();
                return m.getValue();
            }
        }
        return BigDecimal.ZERO;
    }

    private static java.util.Optional<String> identifier(List<Identifier> ids, String system) {
        return ids.stream().filter(i -> system.equals(i.getSystem()) && i.hasValue()).map(Identifier::getValue).findFirst();
    }

    private static void trace(X12Writer w, Inquiry276.ClaimQuery q) {
        w.segment("TRN", "2", q.trace().element(2));
    }

    private static void echo(X12Writer w, X12Party p) {
        w.segment("NM1", p.entityCode(), p.entityType(), p.lastOrOrganization(), p.first(), p.middle(), null,
                p.suffix(), p.idQualifier(), p.id());
    }

    private static X12Writer.Composite composite(X12Writer w, String stc01) {
        return w.composite(stc01.split(":"));
    }

    /** A not-found answer is dated with the service date asked about (or today). */
    private static LocalDate statusDate(Inquiry276.ClaimQuery q, LocalDate today) {
        return q.service() != null ? q.service().start() : today;
    }

    static String amount(BigDecimal v) {
        if (v == null) {
            return null;
        }
        BigDecimal s = v.stripTrailingZeros();
        return (s.signum() == 0 ? BigDecimal.ZERO : s).toPlainString();
    }
}
