// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.eligibility;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.springframework.stereotype.Service;

import com.jose.hippa.fhir.PayerData;
import com.jose.hippa.fhir.X12Fhir;

/**
 * Answers a 270 from the FHIR store: finds the payer, the member by member id, checks the demographics the
 * provider sent, and asks the FHIR server for the eligibility answer ({@code CoverageEligibilityRequest/$submit}).
 *
 * <p>Demographic rules (2100C/2100D AAA reasons, in this order):
 * <ul>
 *   <li>72 – member id missing or not found for this payer;</li>
 *   <li>73 – last name missing or different, or first name sent and different;</li>
 *   <li>71 – date of birth sent and different; 58 – neither first name nor date of birth sent.</li>
 * </ul>
 */
@Service
public class EligibilityService {

    private final PayerData data;

    public EligibilityService(PayerData data) {
        this.data = data;
    }

    public EligibilityAnswer answer(Inquiry270 inquiry) {
        String payerId = inquiry.source().party().id();
        Optional<Organization> payer = data.payer(payerId);
        if (payer.isEmpty()) {
            return new EligibilityAnswer(inquiry, null, "79", List.of());
        }
        String payerRef = payer.get().getIdElement().toUnqualifiedVersionless().getValue();
        Optional<Resource> provider = data.provider("XX".equals(inquiry.receiver().party().idQualifier())
                ? inquiry.receiver().party().id() : null);
        List<EligibilityAnswer.PersonAnswer> people = new ArrayList<>();
        for (Inquiry270.Person subscriber : inquiry.subscribers()) {
            people.add(person(subscriber, payerRef, provider.orElse(null), subscriber.party().id()));
        }
        return new EligibilityAnswer(inquiry, payer.get(), null, people);
    }

    private EligibilityAnswer.PersonAnswer person(Inquiry270.Person p, String payerRef, Resource provider, String policyId) {
        List<EligibilityAnswer.PersonAnswer> dependents = new ArrayList<>();
        for (Inquiry270.Person d : p.dependents()) {
            dependents.add(person(d, payerRef, provider, policyId));
        }
        String memberId = p.party() == null || !p.party().hasId() ? policyId : p.party().id();
        if (memberId == null || memberId.isBlank()) {
            return rejected(p, List.of("72"), dependents);
        }
        List<Coverage> coverages = data.coverages(memberId, payerRef);
        if (coverages.isEmpty()) {
            return rejected(p, List.of("72"), dependents);
        }
        // The member id may be the policy's: pick the covered person whose name matches, else the policy holder.
        // A person with several coverages (medical and dental, for example): the one that fits the inquiry.
        List<Coverage> matching = new ArrayList<>();
        Patient patient = null;
        for (Coverage c : coverages) {
            Patient candidate = data.patient(c.getBeneficiary().getReference());
            if (namesMatch(p, candidate)) {
                matching.add(c);
                patient = patient == null ? candidate : patient;
            }
        }
        Coverage chosen = matching.isEmpty() ? null : preferred(matching, p.serviceTypes());
        if (chosen != null && !chosen.getBeneficiary().getReference().equals(matching.get(0).getBeneficiary().getReference())) {
            patient = data.patient(chosen.getBeneficiary().getReference());
        }
        if (chosen == null) {
            chosen = coverages.stream().filter(EligibilityService::isSelf).findFirst().orElse(coverages.get(0));
            patient = data.patient(chosen.getBeneficiary().getReference());
        }
        List<String> rejects = demographics(p, patient);
        if (!rejects.isEmpty()) {
            return rejected(p, rejects, dependents);
        }
        CoverageEligibilityResponse eligibility = data.submitEligibility(request(p, patient, chosen, payerRef, provider));
        return new EligibilityAnswer.PersonAnswer(p, List.of(), patient, chosen, memberIdOf(chosen, memberId),
                eligibility, dependents);
    }

    static List<String> demographics(Inquiry270.Person p, Patient patient) {
        List<String> rejects = new ArrayList<>();
        HumanName name = patient.getNameFirstRep();
        String last = p.party() == null ? "" : p.party().lastOrOrganization();
        String first = p.party() == null ? "" : p.party().first();
        boolean lastOk = !last.isBlank() && same(last, name.getFamily());
        boolean firstOk = first.isBlank() || same(first, name.getGiven().isEmpty() ? "" : name.getGiven().get(0).getValue());
        if (!lastOk || !firstOk) {
            rejects.add("73");
        }
        if (p.hasDob()) {
            LocalDate dob = patient.hasBirthDate() ? toLocalDate(patient.getBirthDate()) : null;
            if (dob == null || !dob.equals(p.dob())) {
                rejects.add("71");
            }
        } else if (first.isBlank()) {
            rejects.add("58");
        }
        return rejects;
    }

    private static boolean namesMatch(Inquiry270.Person p, Patient patient) {
        if (p.party() == null || patient == null) {
            return false;
        }
        HumanName name = patient.getNameFirstRep();
        boolean last = same(p.party().lastOrOrganization(), name.getFamily());
        boolean first = p.party().first().isBlank()
                || same(p.party().first(), name.getGiven().isEmpty() ? "" : name.getGiven().get(0).getValue());
        return last && first;
    }

    /**
     * Of a person's coverages, the one to answer with: an active coverage before an inactive one, then one whose
     * kind (medical, dental, vision, pharmacy, from Coverage.type) fits the requested service types; otherwise the
     * first. Keeps the FHIR store's order among equals.
     */
    static Coverage preferred(List<Coverage> coverages, List<String> serviceTypes) {
        String wanted = kindOfServices(serviceTypes);
        Coverage best = null;
        int bestScore = -1;
        for (Coverage c : coverages) {
            int score = (c.getStatus() == Coverage.CoverageStatus.ACTIVE ? 2 : 0) + (wanted.equals(kindOf(c)) ? 1 : 0);
            if (score > bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return best;
    }

    /** dental, vision, pharmacy or medical, from the X12 service type codes (empty or 30 = medical). */
    static String kindOfServices(List<String> serviceTypes) {
        for (String t : serviceTypes) {
            switch (t) {
                case "23", "24", "25", "26", "27", "28", "35", "36", "37", "38", "39", "40", "41":
                    return "dental";
                case "AL", "AM", "AN", "AO":
                    return "vision";
                case "88", "89", "90", "91", "92":
                    return "pharmacy";
                default:
                    break;
            }
        }
        return "medical";
    }

    /** dental, vision, pharmacy or medical, from the coverage's type (no type = medical). */
    static String kindOf(Coverage c) {
        String text = c.getType().getCoding().stream().map(cd -> cd.getCode() + " " + cd.getDisplay())
                .reduce(c.getType().getText() == null ? "" : c.getType().getText(), (a, b) -> a + " " + b)
                .toLowerCase(java.util.Locale.ROOT);
        if (text.contains("dental")) {
            return "dental";
        }
        if (text.contains("vision")) {
            return "vision";
        }
        if (text.contains("pharmacy") || text.contains("drug")) {
            return "pharmacy";
        }
        return "medical";
    }

    private static boolean isSelf(Coverage c) {
        return c.getRelationship().getCoding().stream().anyMatch(cd -> "self".equals(cd.getCode()));
    }

    /** The member's own id (Coverage.identifier MB) when there is one, otherwise the policy id. */
    static String memberIdOf(Coverage c, String asked) {
        for (Identifier i : c.getIdentifier()) {
            if (X12Fhir.MEMBER_ID.equals(i.getSystem()) && i.hasValue()) {
                return i.getValue();
            }
        }
        return c.hasSubscriberId() ? c.getSubscriberId() : asked;
    }

    private static CoverageEligibilityRequest request(Inquiry270.Person p, Patient patient, Coverage coverage,
                                                      String payerRef, Resource provider) {
        CoverageEligibilityRequest r = new CoverageEligibilityRequest();
        r.setStatus(CoverageEligibilityRequest.EligibilityRequestStatus.ACTIVE);
        r.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.VALIDATION);
        r.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.BENEFITS);
        r.setPatient(new Reference(patient.getIdElement().toUnqualifiedVersionless().getValue()));
        r.setInsurer(new Reference(payerRef));
        r.setCreated(new Date());
        if (provider != null) {
            r.setProvider(new Reference(provider.getIdElement().toUnqualifiedVersionless().getValue()));
        }
        if (p.service() == null || p.service().single()) {
            LocalDate d = p.service() == null ? LocalDate.now() : p.service().start();
            r.setServiced(new DateType(java.sql.Date.valueOf(d)));
        } else {
            r.setServiced(new Period().setStart(java.sql.Date.valueOf(p.service().start()))
                    .setEnd(java.sql.Date.valueOf(p.service().end())));
        }
        r.addInsurance().setFocal(true).setCoverage(new Reference(coverage.getIdElement().toUnqualifiedVersionless().getValue()));
        List<String> types = p.serviceTypes().isEmpty() ? List.of("30") : p.serviceTypes();
        for (String t : types) {
            r.addItem().setCategory(new CodeableConcept().addCoding(
                    new org.hl7.fhir.r4.model.Coding(X12Fhir.X12_SERVICE_TYPE, t, null)));
        }
        return r;
    }

    private static EligibilityAnswer.PersonAnswer rejected(Inquiry270.Person p, List<String> rejects,
                                                          List<EligibilityAnswer.PersonAnswer> dependents) {
        return new EligibilityAnswer.PersonAnswer(p, rejects, null, null, null, null, dependents);
    }

    /** Names compared without case, accents ignored, repeated spaces collapsed. */
    public static boolean same(String a, String b) {
        return normalize(a).equals(normalize(b)) && !normalize(a).isEmpty();
    }

    private static String normalize(String s) {
        return s == null ? "" : com.jose.hippa.x12.X12Text.basic(s);
    }

    private static LocalDate toLocalDate(Date d) {
        return java.time.Instant.ofEpochMilli(d.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
