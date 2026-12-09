// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.claims;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Resource;
import org.springframework.stereotype.Service;

import com.jose.hippa.fhir.PayerData;
import com.jose.hippa.fhir.PayerData.ClaimWithResponse;
import com.jose.hippa.fhir.X12Fhir;

/**
 * Answers a 276 from the FHIR store. The provider must be known (NPI); the subscriber is found by member id
 * and last name (and date of birth when sent); a dependent among the people covered by that policy. Only the
 * provider's own claims with this payer are searched.
 *
 * <p>Claim matching: a claim identifier that was sent (REF*1K payer claim number, REF*D9 clearinghouse trace,
 * REF*EJ patient control number, REF*XZ prescription number) must match; then bill type (REF*BLT), total
 * charge (AMT*T3), service lines (SVC code and charge, REF*FJ) and, when no claim identifier was sent, the
 * service dates (DTP*472) must match too. When nothing matches: D0:599 if a claim identifier was sent,
 * D0:32 if the group number (REF*6P) is not the member's, otherwise D0:35.
 */
@Service
public class ClaimStatusService {

    private final PayerData data;

    public ClaimStatusService(PayerData data) {
        this.data = data;
    }

    public ClaimStatusAnswer answer(Inquiry276 inquiry) {
        Optional<Organization> payer = data.payer(inquiry.payer().party().id());
        List<ClaimStatusAnswer.ProviderAnswer> providers = new ArrayList<>();
        for (Inquiry276.Provider p : inquiry.providers()) {
            Optional<Resource> provider = "XX".equals(p.party().idQualifier()) ? data.provider(p.party().id()) : Optional.empty();
            if (provider.isEmpty() || payer.isEmpty()) {
                providers.add(new ClaimStatusAnswer.ProviderAnswer(p, provider.isEmpty() ? "E0:24:1P" : "E0:24:PR", List.of()));
                continue;
            }
            String payerRef = ref(payer.get());
            String providerRef = ref(provider.get());
            List<ClaimStatusAnswer.PersonAnswer> people = new ArrayList<>();
            for (Inquiry276.Person s : p.subscribers()) {
                people.add(subscriber(s, payerRef, providerRef));
            }
            providers.add(new ClaimStatusAnswer.ProviderAnswer(p, null, people));
        }
        return new ClaimStatusAnswer(inquiry, payer.orElse(null), providers);
    }

    private ClaimStatusAnswer.PersonAnswer subscriber(Inquiry276.Person s, String payerRef, String providerRef) {
        List<Coverage> coverages = data.coverages(s.party().id(), payerRef);
        List<ClaimStatusAnswer.PersonAnswer> dependents = new ArrayList<>();
        for (Inquiry276.Person d : s.dependents()) {
            Match m = find(coverages, d, false);
            dependents.add(m == null ? rejected(d, "D0:26:03")
                    : new ClaimStatusAnswer.PersonAnswer(d, null, ref(m.patient()), claims(d, m, payerRef, providerRef), List.of()));
        }
        if (!s.dependents().isEmpty()) {
            // the inquiry is about the dependents; the subscriber level only carries them
            return new ClaimStatusAnswer.PersonAnswer(s, null, null, List.of(), dependents);
        }
        Match m = find(coverages, s, true);
        if (m == null) {
            return rejected(s, "D0:26:IL");
        }
        return new ClaimStatusAnswer.PersonAnswer(s, null, ref(m.patient()), claims(s, m, payerRef, providerRef), dependents);
    }

    private record Match(Patient patient, Coverage coverage) {}

    /** The covered person with this last name (and first name / date of birth when sent). */
    private Match find(List<Coverage> coverages, Inquiry276.Person asked, boolean subscriber) {
        for (Coverage c : coverages) {
            Patient patient = data.patient(c.getBeneficiary().getReference());
            HumanName name = patient.getNameFirstRep();
            boolean last = same(asked.party().lastOrOrganization(), name.getFamily());
            boolean first = asked.party().first().isBlank()
                    || same(asked.party().first(), name.getGiven().isEmpty() ? "" : name.getGiven().get(0).getValue());
            LocalDate dob = patient.hasBirthDate() ? toLocalDate(patient.getBirthDate()) : null;
            boolean dobOk = asked.dobRaw().isBlank() || (dob != null && com.jose.hippa.x12.X12Dates.format(dob).equals(asked.dobRaw()));
            if (last && first && dobOk) {
                return new Match(patient, c);
            }
        }
        return null;
    }

    private List<ClaimStatusAnswer.ClaimAnswer> claims(Inquiry276.Person p, Match m, String payerRef, String providerRef) {
        List<ClaimWithResponse> all = data.claims(ref(m.patient()), payerRef, providerRef);
        List<ClaimStatusAnswer.ClaimAnswer> out = new ArrayList<>();
        for (Inquiry276.ClaimQuery q : p.claims()) {
            List<ClaimWithResponse> matches = all.stream().filter(c -> matches(q, c, m.coverage())).toList();
            out.add(new ClaimStatusAnswer.ClaimAnswer(q, matches.isEmpty() ? notFoundCode(q, m.coverage()) : null, matches));
        }
        return out;
    }

    static boolean matches(Inquiry276.ClaimQuery q, ClaimWithResponse cr, Coverage coverage) {
        Claim c = cr.claim();
        if (c.getStatus() == Claim.ClaimStatus.ENTEREDINERROR) {
            return false;
        }
        boolean hasClaimId = false;
        String payerClaim = q.ref("1K");
        if (!payerClaim.isBlank()) {
            hasClaimId = true;
            if (cr.response() == null || !hasIdentifier(cr.response().getIdentifier(), X12Fhir.PAYER_CLAIM_CONTROL_NUMBER, payerClaim)) {
                return false;
            }
        }
        String trace = q.ref("D9");
        if (!trace.isBlank()) {
            hasClaimId = true;
            if (!hasIdentifier(c.getIdentifier(), X12Fhir.CLEARINGHOUSE_TRACE, trace)) {
                return false;
            }
        }
        String pcn = q.ref("EJ");
        if (!pcn.isBlank()) {
            hasClaimId = true;
            if (!hasIdentifier(c.getIdentifier(), X12Fhir.PATIENT_CONTROL_NUMBER, pcn)) {
                return false;
            }
        }
        if (!q.ref("XZ").isBlank()) {
            return false; // prescription numbers are not kept on claims
        }
        String billType = q.ref("BLT");
        if (!billType.isBlank() && !billType.equals(billType(c))) {
            return false;
        }
        String group = q.ref("6P");
        if (!group.isBlank() && !group.equals(groupOf(coverage))) {
            return false;
        }
        if (q.charge() != null && (!c.hasTotal() || q.charge().compareTo(c.getTotal().getValue()) != 0)) {
            return false;
        }
        if (!hasClaimId && q.service() != null && !q.service().overlaps(start(c), end(c))) {
            return false;
        }
        for (Inquiry276.LineQuery line : q.lines()) {
            if (c.getItem().stream().noneMatch(i -> lineMatches(line, i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean lineMatches(Inquiry276.LineQuery q, Claim.ItemComponent item) {
        Coding code = item.getProductOrService().getCodingFirstRep();
        if (!q.code().equals(code.getCode()) || !X12Fhir.serviceQualifier(code.getSystem()).equals(q.qualifier())) {
            return false;
        }
        BigDecimal charge = q.charge();
        if (charge != null && (!item.hasNet() || charge.compareTo(item.getNet().getValue()) != 0)) {
            return false;
        }
        if (!q.lineControlNumber().isBlank()) {
            Extension e = item.getExtensionByUrl(X12Fhir.EXT_LINE_ITEM_CONTROL_NUMBER);
            return e != null && q.lineControlNumber().equals(e.getValue().primitiveValue());
        }
        return true;
    }

    static String notFoundCode(Inquiry276.ClaimQuery q, Coverage coverage) {
        if (!q.ref("1K").isBlank() || !q.ref("D9").isBlank() || !q.ref("XZ").isBlank()) {
            return "D0:599";
        }
        String group = q.ref("6P");
        if (!group.isBlank() && !group.equals(groupOf(coverage))) {
            return "D0:32";
        }
        return "D0:35";
    }

    static String billType(Claim c) {
        for (Claim.SupportingInformationComponent s : c.getSupportingInfo()) {
            if (s.getCategory().getCoding().stream().anyMatch(cd -> "typeofbill".equals(cd.getCode())) && s.hasCode()) {
                return s.getCode().getCodingFirstRep().getCode();
            }
        }
        return "";
    }

    static String groupOf(Coverage c) {
        for (Coverage.ClassComponent cls : c.getClass_()) {
            if (cls.getType().getCoding().stream().anyMatch(cd -> "group".equals(cd.getCode()))) {
                return cls.getValue();
            }
        }
        return "";
    }

    static LocalDate start(Claim c) {
        if (c.hasBillablePeriod() && c.getBillablePeriod().hasStart()) {
            return toLocalDate(c.getBillablePeriod().getStart());
        }
        return null;
    }

    static LocalDate end(Claim c) {
        if (c.hasBillablePeriod() && c.getBillablePeriod().hasEnd()) {
            return toLocalDate(c.getBillablePeriod().getEnd());
        }
        return start(c);
    }

    private static boolean hasIdentifier(List<Identifier> ids, String system, String value) {
        return ids.stream().anyMatch(i -> system.equals(i.getSystem()) && value.equals(i.getValue()));
    }

    private static ClaimStatusAnswer.PersonAnswer rejected(Inquiry276.Person p, String code) {
        return new ClaimStatusAnswer.PersonAnswer(p, code, null, List.of(), List.of());
    }

    private static String ref(Resource r) {
        return r.getIdElement().toUnqualifiedVersionless().getValue();
    }

    private static boolean same(String a, String b) {
        return com.jose.hippa.eligibility.EligibilityService.same(a, b);
    }

    static LocalDate toLocalDate(Date d) {
        return java.time.Instant.ofEpochMilli(d.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
