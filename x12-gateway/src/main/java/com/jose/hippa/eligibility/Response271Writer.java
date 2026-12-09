// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.eligibility;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.UnsignedIntType;

import com.jose.hippa.fhir.X12Fhir;
import com.jose.hippa.x12.X12Dates;
import com.jose.hippa.x12.X12Party;
import com.jose.hippa.x12.X12Segment;
import com.jose.hippa.x12.X12Text;
import com.jose.hippa.x12.X12Writer;

/**
 * Writes the 271 (005010X279A1) for an {@link EligibilityAnswer}: one transaction set echoing the inquiry's
 * HL structure (20 payer, 21 provider, 22 subscriber, 23 dependent) and trace numbers.
 *
 * <p>2100C/D order: NM1, REF (EJ echoed, 6P group), N3, N4, AAA, DMG. 2110C/D benefits come from the FHIR
 * eligibility response: EB*1 active (EB06 = item term), EB*I not covered, EB*6 inactive, EB*C deductible
 * (EB06 23 calendar year amount, 29 remaining), EB*B copay, EB*A coinsurance; EB12 = W (network not
 * applicable). After the benefit lines, DTP*348 gives the benefit begin date.
 */
public final class Response271Writer {

    public static final String IMPLEMENTATION = "005010X279A1";
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");

    private Response271Writer() {}

    public static void write(X12Writer w, EligibilityAnswer answer, String controlNumber, LocalDateTime now) {
        Inquiry270 q = answer.inquiry();
        w.transaction("271", controlNumber, IMPLEMENTATION);
        w.segment("BHT", "0022", "11", q.bht().element(3), X12Dates.format(now.toLocalDate()), now.format(HHMM));

        // 2000A / 2100A information source
        w.segment("HL", q.source().hlId(), null, "20", "1");
        X12Party src = q.source().party();
        String payerName = answer.payer() != null && answer.payer().hasName() ? X12Text.basic(answer.payer().getName()) : src.lastOrOrganization();
        w.segment("NM1", "PR", "2", payerName, null, null, null, null, src.idQualifier(), src.id());
        if (answer.payerReject() != null) {
            w.segment("AAA", "N", null, answer.payerReject(), "C");
            w.endTransaction();
            return;
        }

        // 2000B / 2100B information receiver (as sent)
        w.segment("HL", q.receiver().hlId(), q.source().hlId(), "21", "1");
        X12Party rcv = q.receiver().party();
        w.segment("NM1", rcv.entityCode(), rcv.entityType(), rcv.lastOrOrganization(), rcv.first(), rcv.middle(), null,
                rcv.suffix(), rcv.idQualifier(), rcv.id());

        for (EligibilityAnswer.PersonAnswer s : answer.people()) {
            person(w, s, q.receiver().hlId(), "22", "IL");
            for (EligibilityAnswer.PersonAnswer d : s.dependents()) {
                person(w, d, s.request().hlId(), "23", "03");
            }
        }
        w.endTransaction();
    }

    private static void person(X12Writer w, EligibilityAnswer.PersonAnswer a, String parentHl, String level, String entity) {
        Inquiry270.Person p = a.request();
        w.segment("HL", p.hlId(), parentHl, level, a.dependents().isEmpty() ? "0" : "1");
        for (X12Segment trn : p.traces()) {
            // the provider's trace (TRN*1) comes back as a referenced trace (TRN*2)
            w.segment("TRN", "2", trn.element(2), trn.element(3), trn.element(4));
        }
        if (a.found()) {
            HumanName name = a.patient().getNameFirstRep();
            String first = name.getGiven().isEmpty() ? null : name.getGiven().get(0).getValue();
            String middle = name.getGiven().size() > 1 ? name.getGiven().get(1).getValue() : null;
            w.segment("NM1", entity, "1", X12Text.basic(name.getFamily()), X12Text.basic(first), X12Text.basic(middle),
                    null, null, "MI", a.memberId());
        } else {
            X12Party asked = p.party();
            w.segment("NM1", entity, "1", asked.lastOrOrganization(), asked.first(), asked.middle(), null, asked.suffix(),
                    asked.idQualifier(), asked.id());
        }
        String pcn = p.ref("EJ");
        if (!pcn.isBlank()) {
            w.segment("REF", "EJ", pcn);
        }
        if (a.found()) {
            String group = classValue(a.coverage(), "group");
            if (group != null) {
                w.segment("REF", "6P", group);
            }
            address(w, a.patient());
        }
        for (String reject : a.rejects()) {
            w.segment("AAA", "N", null, reject, "C");
        }
        if (a.found()) {
            Patient pt = a.patient();
            if (pt.hasBirthDate()) {
                w.segment("DMG", "D8", X12Dates.format(toLocalDate(pt.getBirthDate())), gender(pt.getGender()));
            }
            benefits(w, a.eligibility());
        } else if (p.hasDob()) {
            // a rejected inquiry gets back the date of birth it sent (DMG03 gender is not echoed)
            w.segment("DMG", "D8", p.dobRaw());
        }
    }

    private static void address(X12Writer w, Patient pt) {
        if (!pt.hasAddress()) {
            return;
        }
        Address a = pt.getAddressFirstRep();
        if (!a.getLine().isEmpty()) {
            w.segment("N3", X12Text.basic(a.getLine().get(0).getValue()),
                    a.getLine().size() > 1 ? X12Text.basic(a.getLine().get(1).getValue()) : null);
        }
        if (a.hasCity() || a.hasState() || a.hasPostalCode()) {
            w.segment("N4", X12Text.basic(a.getCity()), X12Text.basic(a.getState()), a.getPostalCode());
        }
    }

    private static void benefits(X12Writer w, CoverageEligibilityResponse r) {
        if (r == null) {
            return;
        }
        boolean anyActive = false;
        LocalDate benefitBegin = null;
        for (CoverageEligibilityResponse.InsuranceComponent ins : r.getInsurance()) {
            if (ins.hasBenefitPeriod() && ins.getBenefitPeriod().hasStart()) {
                benefitBegin = toLocalDate(ins.getBenefitPeriod().getStart());
            }
            if (!ins.getInforce()) {
                String category = ins.getItem().isEmpty() ? "30" : code(ins.getItemFirstRep().getCategory(), X12Fhir.X12_SERVICE_TYPE, "30");
                w.segment("EB", "6", "IND", category, null, null, null, null, null, null, null, null, "W");
                continue;
            }
            for (CoverageEligibilityResponse.ItemsComponent item : ins.getItem()) {
                String category = code(item.getCategory(), X12Fhir.X12_SERVICE_TYPE, "30");
                if (item.getExcluded()) {
                    w.segment("EB", "I", null, category, null, null, null, null, null, null, null, null, "W");
                    continue;
                }
                anyActive = true;
                String level = "family".equals(code(item.getUnit(), null, "individual")) ? "FAM" : "IND";
                String term = item.hasTerm() ? code(item.getTerm(), null, null) : null;
                w.segment("EB", "1", level, category, null, null, term, null, null, null, null, null, "W");
                for (CoverageEligibilityResponse.BenefitComponent b : item.getBenefit()) {
                    benefit(w, level, category, b);
                }
            }
        }
        if (anyActive && benefitBegin != null) {
            w.segment("DTP", "348", "D8", X12Dates.format(benefitBegin));
        }
        if (r.getOutcome() == Enumerations.RemittanceOutcome.ERROR && r.getInsurance().isEmpty()) {
            w.segment("EB", "6", "IND", "30", null, null, null, null, null, null, null, null, "W");
        }
    }

    private static void benefit(X12Writer w, String level, String category, CoverageEligibilityResponse.BenefitComponent b) {
        String type = code(b.getType(), X12Fhir.BENEFIT_TYPE, "");
        switch (type) {
            case "deductible" -> {
                if (b.getAllowed() instanceof Money allowed) {
                    w.segment("EB", "C", level, category, null, null, "23", amount(allowed.getValue()), null, null, null, null, "W");
                    if (b.getUsed() instanceof Money used && used.hasValue()) {
                        BigDecimal remaining = allowed.getValue().subtract(used.getValue()).max(BigDecimal.ZERO);
                        w.segment("EB", "C", level, category, null, null, "29", amount(remaining), null, null, null, null, "W");
                    }
                }
            }
            case "copay" -> {
                if (b.getAllowed() instanceof Money m) {
                    w.segment("EB", "B", level, category, null, null, null, amount(m.getValue()), null, null, null, null, "W");
                }
            }
            case "copay-percent" -> {
                if (b.getAllowed() instanceof UnsignedIntType pct) {
                    BigDecimal fraction = BigDecimal.valueOf(pct.getValue()).movePointLeft(2);
                    w.segment("EB", "A", level, category, null, null, null, null, amount(fraction), null, null, null, "W");
                }
            }
            default -> { }
        }
    }

    private static String classValue(Coverage c, String type) {
        for (Coverage.ClassComponent cls : c.getClass_()) {
            if (cls.getType().getCoding().stream().anyMatch(cd -> type.equals(cd.getCode())) && cls.hasValue()) {
                return cls.getValue();
            }
        }
        return null;
    }

    private static String code(CodeableConcept cc, String system, String fallback) {
        if (cc == null) {
            return fallback;
        }
        List<Coding> codings = cc.getCoding();
        for (Coding c : codings) {
            if ((system == null || system.equals(c.getSystem())) && c.hasCode()) {
                return c.getCode();
            }
        }
        return fallback;
    }

    /** X12 decimal: no trailing zeros, no exponent ("25", "0.2", "-89.54"). */
    static String amount(BigDecimal v) {
        if (v == null) {
            return null;
        }
        BigDecimal s = v.stripTrailingZeros();
        return (s.signum() == 0 ? BigDecimal.ZERO : s).toPlainString();
    }

    private static String gender(Enumerations.AdministrativeGender g) {
        if (g == null) {
            return null;
        }
        return switch (g) {
            case MALE -> "M";
            case FEMALE -> "F";
            default -> "U";
        };
    }

    private static LocalDate toLocalDate(Date d) {
        return java.time.Instant.ofEpochMilli(d.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
