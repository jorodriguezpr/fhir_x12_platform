// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.hl7.fhir.r4.model.AuditEvent;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.StringType;

import com.jose.hippa.fhir.PayerData;
import com.jose.hippa.fhir.X12Fhir;

/**
 * In-memory payer data (synthetic people) standing in for the FHIR server. The eligibility answer imitates
 * the server's evaluator: plan benefit types 30 and AI, deductible 0 with 0 used, category 20 not covered.
 */
public class FakePayerData implements PayerData {

    public final List<Organization> payers = new ArrayList<>();
    public final List<Resource> providers = new ArrayList<>();
    public final List<Patient> patients = new ArrayList<>();
    public final List<Coverage> coverages = new ArrayList<>();
    public final List<ClaimWithResponse> claims = new ArrayList<>();
    public final List<CoverageEligibilityRequest> submitted = new ArrayList<>();
    public final List<AuditEvent> audits = new ArrayList<>();

    public static FakePayerData sample() {
        FakePayerData d = new FakePayerData();
        Organization payer = new Organization();
        payer.setId("Organization/p1");
        payer.setName("Sample Payer");
        payer.addIdentifier().setSystem(X12Fhir.PAYER_ID).setValue("990000001");
        d.payers.add(payer);

        Practitioner prov = new Practitioner();
        prov.setId("Practitioner/pr1");
        prov.addIdentifier().setSystem(X12Fhir.NPI).setValue("1234567893");
        d.providers.add(prov);

        Patient jane = patient("Patient/sub1", "Doe", "Jane", null, "1980-01-01", Enumerations.AdministrativeGender.FEMALE);
        jane.addAddress().addLine("1 Main St").setCity("San Juan").setState("PR").setPostalCode("00901");
        Patient john = patient("Patient/dep1", "Doe", "John", "J", "2010-05-05", Enumerations.AdministrativeGender.MALE);
        d.patients.add(jane);
        d.patients.add(john);

        d.coverages.add(coverage("Coverage/c1", "M0001", null, jane, jane, "self"));
        d.coverages.add(coverage("Coverage/c2", "M0001", "M0002", john, jane, "child"));
        return d;
    }

    static Patient patient(String id, String family, String given, String middle, String dob, Enumerations.AdministrativeGender g) {
        Patient p = new Patient();
        p.setId(id);
        var name = p.addName().setFamily(family).addGiven(given);
        if (middle != null) {
            name.addGiven(middle);
        }
        p.setBirthDateElement(new DateType(dob));
        p.setGender(g);
        return p;
    }

    static Coverage coverage(String id, String policyId, String memberId, Patient beneficiary, Patient subscriber, String rel) {
        Coverage c = new Coverage();
        c.setId(id);
        c.setStatus(Coverage.CoverageStatus.ACTIVE);
        c.setSubscriberId(policyId);
        if (memberId != null) {
            c.addIdentifier().setSystem(X12Fhir.MEMBER_ID).setValue(memberId)
                    .setType(new CodeableConcept(new Coding(X12Fhir.V2_IDENTIFIER_TYPE, "MB", null)));
        }
        c.setBeneficiary(new Reference(beneficiary.getId()));
        c.setSubscriber(new Reference(subscriber.getId()));
        c.setRelationship(new CodeableConcept(new Coding("http://terminology.hl7.org/CodeSystem/subscriber-relationship", rel, null)));
        c.addPayor(new Reference("Organization/p1"));
        c.addClass_().setType(new CodeableConcept(new Coding(X12Fhir.COVERAGE_CLASS, "group", null))).setValue("GRP1");
        c.setPeriod(new Period().setStartElement(new org.hl7.fhir.r4.model.DateTimeType("2011-01-01")));
        return c;
    }

    /** A finalized claim with a paid line, as the CAQH examples. */
    public Claim addPaidClaim(String patient, String claimNumber) {
        Claim c = new Claim();
        c.setId("Claim/cl1");
        c.setStatus(Claim.ClaimStatus.ACTIVE);
        c.setPatient(new Reference(patient));
        c.setInsurer(new Reference("Organization/p1"));
        c.setProvider(new Reference("Practitioner/pr1"));
        c.addIdentifier(new Identifier().setSystem(X12Fhir.PATIENT_CONTROL_NUMBER).setValue("PCN365"));
        c.addIdentifier(new Identifier().setSystem(X12Fhir.CLEARINGHOUSE_TRACE).setValue("TRACE9"));
        c.setTotal(new Money().setValue(new BigDecimal("40")).setCurrency("USD"));
        c.setBillablePeriod(new Period().setStart(date("2012-12-15")).setEnd(date("2012-12-15")));
        c.addSupportingInfo().setSequence(1)
                .setCategory(new CodeableConcept(new Coding(X12Fhir.SUPPORTING_INFO_TYPE, "typeofbill", null)))
                .setCode(new CodeableConcept(new Coding(X12Fhir.TYPE_OF_BILL, "111", null)));
        Claim.ItemComponent item = c.addItem().setSequence(1)
                .setProductOrService(new CodeableConcept(new Coding(X12Fhir.CPT, "90806", null)))
                .setNet(new Money().setValue(new BigDecimal("40"))).setQuantity(new Quantity(1))
                .setServiced(new DateType(date("2012-12-15")));
        item.addExtension(new Extension(X12Fhir.EXT_LINE_ITEM_CONTROL_NUMBER, new StringType("1")));

        ClaimResponse r = new ClaimResponse();
        r.setId("ClaimResponse/r1");
        r.setRequest(new Reference("Claim/cl1"));
        r.addIdentifier().setSystem(X12Fhir.PAYER_CLAIM_CONTROL_NUMBER).setValue(claimNumber);
        r.setCreated(date("2013-02-08"));
        r.setOutcome(ClaimResponse.RemittanceOutcome.COMPLETE);
        r.getPayment().setAmount(new Money().setValue(new BigDecimal("30"))).setDate(date("2013-02-08"))
                .setIdentifier(new Identifier().setValue("000006015"));
        r.addItem().setItemSequence(1).addAdjudication()
                .setCategory(new CodeableConcept(new Coding(X12Fhir.ADJUDICATION, "benefit", null)))
                .setAmount(new Money().setValue(new BigDecimal("30")));
        r.addExtension(status("F1", "1", null));
        claims.add(new ClaimWithResponse(c, r));
        return c;
    }

    public static Extension status(String category, String code, String entity) {
        Extension e = new Extension(X12Fhir.EXT_CLAIM_STATUS);
        e.addExtension("category", new Coding(X12Fhir.X12_CLAIM_STATUS_CATEGORY, category, null));
        e.addExtension("status", new Coding(X12Fhir.X12_CLAIM_STATUS, code, null));
        if (entity != null) {
            e.addExtension("entity", new Coding(X12Fhir.X12_ENTITY, entity, null));
        }
        return e;
    }

    public static java.util.Date date(String iso) {
        return java.sql.Date.valueOf(LocalDate.parse(iso));
    }

    // ------------------------------------------------------------------ PayerData
    @Override
    public Optional<Organization> payer(String identifier) {
        return payers.stream().filter(o -> o.getIdentifier().stream().anyMatch(i -> i.getValue().equals(identifier))).findFirst();
    }

    @Override
    public Optional<Resource> provider(String npi) {
        return providers.stream().filter(r -> ((Practitioner) r).getIdentifier().stream()
                .anyMatch(i -> X12Fhir.NPI.equals(i.getSystem()) && i.getValue().equals(npi))).findFirst();
    }

    @Override
    public List<Coverage> coverages(String memberId, String payerReference) {
        return coverages.stream().filter(c -> c.getPayorFirstRep().getReference().equals(payerReference))
                .filter(c -> memberId.equals(c.getSubscriberId())
                        || c.getIdentifier().stream().anyMatch(i -> memberId.equals(i.getValue())))
                .toList();
    }

    @Override
    public Patient patient(String reference) {
        return patients.stream().filter(p -> p.getId().equals(reference)).findFirst().orElseThrow();
    }

    @Override
    public CoverageEligibilityResponse submitEligibility(CoverageEligibilityRequest request) {
        submitted.add(request);
        CoverageEligibilityResponse r = new CoverageEligibilityResponse();
        r.setOutcome(Enumerations.RemittanceOutcome.COMPLETE);
        CoverageEligibilityResponse.InsuranceComponent ins = r.addInsurance().setInforce(true)
                .setCoverage(request.getInsuranceFirstRep().getCoverage())
                .setBenefitPeriod(new Period().setStart(date("2011-01-01")));
        for (CoverageEligibilityRequest.DetailsComponent d : request.getItem()) {
            String code = d.getCategory().getCodingFirstRep().getCode();
            if ("30".equals(code)) {
                CoverageEligibilityResponse.ItemsComponent item = ins.addItem().setCategory(category("30")).setExcluded(false)
                        .setUnit(new CodeableConcept(new Coding("http://terminology.hl7.org/CodeSystem/unit-type", "individual", null)));
                item.addBenefit().setType(new CodeableConcept(new Coding(X12Fhir.BENEFIT_TYPE, "deductible", null)))
                        .setAllowed(new Money().setValue(BigDecimal.ZERO)).setUsed(new Money().setValue(BigDecimal.ZERO));
                ins.addItem().setCategory(category("AI")).setExcluded(false)
                        .setTerm(new CodeableConcept(new Coding(X12Fhir.X12_TIME_PERIOD, "25", null)));
            } else {
                ins.addItem().setCategory(category(code)).setExcluded(true);
            }
        }
        return r;
    }

    private static CodeableConcept category(String code) {
        return new CodeableConcept(new Coding(X12Fhir.X12_SERVICE_TYPE, code, null));
    }

    @Override
    public List<ClaimWithResponse> claims(String patientReference, String payerReference, String providerReference) {
        return claims.stream().filter(c -> c.claim().getPatient().getReference().equals(patientReference)
                && c.claim().getInsurer().getReference().equals(payerReference)
                && c.claim().getProvider().getReference().equals(providerReference)).toList();
    }

    @Override
    public void audit(AuditEvent event) {
        audits.add(event);
    }
}
