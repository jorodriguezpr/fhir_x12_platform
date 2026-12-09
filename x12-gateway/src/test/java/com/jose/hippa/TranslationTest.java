// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jose.hippa.claims.ClaimStatusService;
import com.jose.hippa.eligibility.EligibilityService;
import com.jose.hippa.soap.X12Processor;
import com.jose.hippa.x12.ControlNumbers;
import com.jose.hippa.x12.StaediCheck;

/** 270 -> FHIR -> 271 and 276 -> FHIR -> 277 with in-memory payer data; every response is re-read with StAEDI. */
class TranslationTest {

    private FakePayerData data;
    private X12Processor processor;

    @BeforeEach
    void setUp() {
        data = FakePayerData.sample();
        processor = new X12Processor(new EligibilityService(data), new ClaimStatusService(data), new ControlNumbers());
    }

    // ------------------------------------------------------------------ 270 / 271
    private static String inquiry270(String subscriberSegments, String eq) {
        String body = "BHT*0022*13*REF0001*20260101*1200~"
                + "HL*1**20*1~NM1*PR*2*SAMPLE PAYER*****PI*990000001~"
                + "HL*2*1*21*1~NM1*1P*2*SAMPLE CLINIC*****XX*1234567893~"
                + "HL*3*2*22*0~" + subscriberSegments + "DTP*291*D8*20260101~EQ*" + eq + "~";
        return envelope("HS", "270", "005010X279A1", body);
    }

    static String envelope(String functionalId, String code, String version, String body) {
        int segments = body.split("~").length + 2;
        return "ISA*00*          *00*          *ZZ*SUBMITTER      *ZZ*RECEIVER       *260101*1200*^*00501*000000101*0*T*:~"
                + "GS*" + functionalId + "*SUBMITTER*RECEIVER*20260101*1200*101*X*" + version + "~"
                + "ST*" + code + "*0001*" + version + "~" + body
                + "SE*" + segments + "*0001~GE*1*101~IEA*1*000000101~";
    }

    private String ask270(String subscriberSegments, String eq) throws Exception {
        X12Processor.Result r = processor.process(X12Processor.TYPE_270, inquiry270(subscriberSegments, eq));
        assertEquals(X12Processor.TYPE_271, r.payloadType(), r.payload());
        assertTrue(StaediCheck.errors(r.payload()).isEmpty(), StaediCheck.errors(r.payload()) + "\n" + r.payload());
        return r.payload();
    }

    @Test
    void subscriberFoundWithBenefits() throws Exception {
        String x12 = ask270("TRN*1*TRACE-1*9876543210~NM1*IL*1*DOE*JANE****MI*M0001~REF*EJ*PCN1~DMG*D8*19800101~", "30");
        assertTrue(x12.contains("~HL*3*2*22*0~TRN*2*TRACE-1*9876543210~NM1*IL*1*DOE*JANE****MI*M0001~REF*EJ*PCN1~REF*6P*GRP1~"
                + "N3*1 MAIN ST~N4*SAN JUAN*PR*00901~DMG*D8*19800101*F~"
                + "EB*1*IND*30*********W~EB*C*IND*30***23*0*****W~EB*C*IND*30***29*0*****W~EB*1*IND*AI***25******W~"
                + "DTP*348*D8*20110101~SE*"), x12);
        assertTrue(x12.contains("~ST*271*0001*005010X279A1~BHT*0022*11*REF0001*"));
        assertTrue(x12.contains("~HL*1**20*1~NM1*PR*2*SAMPLE PAYER*****PI*990000001~HL*2*1*21*1~NM1*1P*2*SAMPLE CLINIC*****XX*1234567893~"));
        CoverageEligibilityRequest sent = data.submitted.get(0);
        assertEquals("Patient/sub1", sent.getPatient().getReference());
        assertEquals("Coverage/c1", sent.getInsuranceFirstRep().getCoverage().getReference());
        assertEquals("Practitioner/pr1", sent.getProvider().getReference());
    }

    @Test
    void dependentWithOwnMemberIdIsReturnedAsSubscriber() throws Exception {
        String x12 = ask270("NM1*IL*1*DOE*JOHN****MI*M0001~DMG*D8*20100505~", "30");
        assertTrue(x12.contains("~NM1*IL*1*DOE*JOHN*J***MI*M0002~REF*6P*GRP1~DMG*D8*20100505*M~EB*1*IND*30"), x12);
    }

    @Test
    void serviceTypeNotCovered() throws Exception {
        String x12 = ask270("NM1*IL*1*DOE*JANE****MI*M0001~DMG*D8*19800101~", "20");
        assertTrue(x12.contains("~EB*I**20*********W~SE*"), x12);
    }

    @Test
    void memberNotFound() throws Exception {
        String x12 = ask270("NM1*IL*1*DOE*JANE****MI*NOPE~DMG*D8*19280101*F~", "30");
        assertTrue(x12.contains("~NM1*IL*1*DOE*JANE****MI*NOPE~AAA*N**72*C~DMG*D8*19280101~SE*"), x12);
        assertTrue(data.submitted.isEmpty());
    }

    @Test
    void wrongLastNameAndBirthDate() throws Exception {
        String x12 = ask270("NM1*IL*1*ROE*JANE****MI*M0001~DMG*D8*19810101~", "30");
        assertTrue(x12.contains("~AAA*N**73*C~AAA*N**71*C~DMG*D8*19810101~SE*"), x12);
    }

    @Test
    void wrongLastNameOnly() throws Exception {
        String x12 = ask270("NM1*IL*1*ROE*JANE****MI*M0001~DMG*D8*19800101~", "30");
        assertTrue(x12.contains("~AAA*N**73*C~DMG*D8*19800101~SE*"), x12);
    }

    @Test
    void noNamesAndNoBirthDate() throws Exception {
        String x12 = ask270("NM1*IL*1******MI*M0001~", "30");
        assertTrue(x12.contains("~AAA*N**73*C~AAA*N**58*C~SE*"), x12);
    }

    @Test
    void unknownPayer() throws Exception {
        String x12 = processor.process(X12Processor.TYPE_270,
                inquiry270("NM1*IL*1*DOE*JANE****MI*M0001~", "30").replace("PI*990000001", "PI*111111111")).payload();
        assertTrue(x12.contains("~NM1*PR*2*SAMPLE PAYER*****PI*111111111~AAA*N**79*C~SE*"), x12);
        assertTrue(StaediCheck.errors(x12).isEmpty());
    }

    @Test
    void syntaxErrorsGetA999() throws Exception {
        // 2100A NM1 missing
        String bad = inquiry270("NM1*IL*1*DOE*JANE****MI*M0001~", "30").replace("NM1*PR*2*SAMPLE PAYER*****PI*990000001~", "");
        X12Processor.Result r = processor.process(X12Processor.TYPE_270, fixCount(bad));
        assertEquals(X12Processor.TYPE_999, r.payloadType());
        assertTrue(r.payload().contains("~IK3*NM1*4*2100A*3~IK5*R*5~AK9*R*1*1*0~"), r.payload());
        assertTrue(StaediCheck.errors(r.payload()).isEmpty());

        // a 270 sent as a 276
        X12Processor.Result wrongType = processor.process(X12Processor.TYPE_276, inquiry270("NM1*IL*1*DOE*JANE****MI*M0001~", "30"));
        assertEquals(X12Processor.TYPE_999, wrongType.payloadType());
        assertTrue(wrongType.payload().contains("~AK2*270*0001*005010X279A1~IK5*R*1~"), wrongType.payload());
    }

    /** Recomputes SE01 of a single-transaction interchange. */
    private static String fixCount(String x12) {
        String[] segs = x12.split("~");
        int st = -1;
        for (int i = 0; i < segs.length; i++) {
            if (segs[i].startsWith("ST*")) {
                st = i;
            }
            if (segs[i].startsWith("SE*")) {
                segs[i] = "SE*" + (i - st + 1) + "*0001";
            }
        }
        return String.join("~", segs) + "~";
    }

    // ------------------------------------------------------------------ 276 / 277
    private static String inquiry276(String npi, String personLoops) {
        String body = "BHT*0010*13*ABC276*20260101*1200~"
                + "HL*1**20*1~NM1*PR*2*SAMPLE PAYER*****PI*990000001~"
                + "HL*2*1*21*1~NM1*41*2*SAMPLE SUBMITTER*****46*X67E~"
                + "HL*3*2*19*1~NM1*1P*2*SAMPLE CLINIC*****XX*" + npi + "~" + personLoops;
        return envelope("HR", "276", "005010X212", body);
    }

    private static final String JANE = "HL*4*3*22*0~DMG*D8*19800101*F~NM1*IL*1*DOE*JANE****MI*M0001~";

    private String ask276(String npi, String personLoops) throws Exception {
        X12Processor.Result r = processor.process(X12Processor.TYPE_276, inquiry276(npi, personLoops));
        assertEquals(X12Processor.TYPE_277, r.payloadType(), r.payload());
        assertTrue(StaediCheck.errors(r.payload()).isEmpty(), StaediCheck.errors(r.payload()) + "\n" + r.payload());
        return r.payload();
    }

    private static final String PAID = "TRN*2*ABC~STC*F1:1*20130208**40*30*20130208**20130208*000006015~REF*1K*224952358~"
            + "REF*BLT*111~REF*EJ*PCN365~";

    @Test
    void claimFoundByPayerClaimNumber() throws Exception {
        data.addPaidClaim("Patient/sub1", "224952358");
        String x12 = ask276("1234567893", JANE + "TRN*1*ABC~REF*1K*224952358~DTP*472*RD8*20121215-20121215~");
        assertTrue(x12.contains("~ST*277*0001*005010X212~BHT*0010*08*ABC276*"), x12);
        assertTrue(x12.contains("~HL*4*3*22*0~NM1*IL*1*DOE*JANE****MI*M0001~" + PAID + "DTP*472*D8*20121215~"
                + "SVC*HC:90806*40*30****1~STC*F1:1*20130208~REF*FJ*1~DTP*472*D8*20121215~SE*"), x12);
    }

    @Test
    void claimFoundByOtherKeys() throws Exception {
        data.addPaidClaim("Patient/sub1", "224952358");
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~REF*EJ*PCN365~AMT*T3*40~DTP*472*RD8*20121215-20121215~").contains(PAID));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~REF*6P*GRP1~DTP*472*RD8*20121215-20121215~").contains(PAID));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~AMT*T3*40~DTP*472*RD8*20121215-20121215~").contains(PAID));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~SVC*HC:90806*40*****1~REF*FJ*1~DTP*472*RD8*20121215-20121215~").contains(PAID));
        String withTrace = ask276("1234567893", JANE + "TRN*1*ABC~REF*D9*TRACE9~DTP*472*RD8*20121215-20121215~");
        assertTrue(withTrace.contains("REF*EJ*PCN365~REF*D9*TRACE9~DTP*472*D8*20121215~"), withTrace);
    }

    @Test
    void claimNotFoundCodes() throws Exception {
        data.addPaidClaim("Patient/sub1", "224952358");
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~REF*1K*NOVALID~DTP*472*RD8*20121215-20121215~")
                .contains("~TRN*2*ABC~STC*D0:599*20121215~SE*"));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~REF*XZ*12345~DTP*472*RD8*20121215-20121215~").contains("STC*D0:599*"));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~AMT*T3*999~DTP*472*RD8*20121215-20121215~").contains("~STC*D0:35*20121215~"));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~REF*6P*BADGRP~DTP*472*RD8*20121215-20121215~").contains("~STC*D0:32*20121215~"));
        assertTrue(ask276("1234567893", JANE + "TRN*1*ABC~REF*6P*GRP1~DTP*472*RD8*20121214-20121214~").contains("~STC*D0:35*20121214~"));
    }

    @Test
    void providerSubscriberAndDependentNotFound() throws Exception {
        String provider = ask276("1111111112", JANE + "TRN*1*ABC~DTP*472*RD8*20121215-20121215~");
        assertTrue(provider.contains("~HL*3*2*19*0~NM1*1P*2*SAMPLE CLINIC*****XX*1111111112~TRN*2*ABC~STC*E0:24:1P*"), provider);
        assertFalse(provider.contains("HL*4*"));

        String subscriber = ask276("1234567893", "HL*4*3*22*0~NM1*IL*1*DOE*JANE****MI*UNKNOWN~TRN*1*ABC~DTP*472*D8*20121215~");
        assertTrue(subscriber.contains("~TRN*2*ABC~STC*D0:26:IL*20121215~"), subscriber);

        String dependent = ask276("1234567893", "HL*4*3*22*1~NM1*IL*1*DOE*JANE****MI*M0001~"
                + "HL*5*4*23~DMG*D8*20000101*M~NM1*QC*1*DOE*NOBODY~TRN*1*ABC~DTP*472*D8*20121215~");
        assertTrue(dependent.contains("~HL*4*3*22*1~NM1*IL*1*DOE*JANE****MI*M0001~HL*5*4*23*0~NM1*QC*1*DOE*NOBODY~TRN*2*ABC~STC*D0:26:03*20121215~"), dependent);
    }

    @Test
    void pendingClaimWithLineStatuses() throws Exception {
        Claim c = data.addPaidClaim("Patient/sub1", "711406759");
        ClaimResponse r = data.claims.get(0).response();
        r.getExtension().clear();
        r.addExtension(FakePayerData.status("P0", "187", null));
        r.setOutcome(ClaimResponse.RemittanceOutcome.QUEUED);
        r.setPayment(null);
        r.getItemFirstRep().addExtension(FakePayerData.status("P0", "0", null));
        r.getItemFirstRep().getAdjudicationFirstRep().getAmount().setValue(BigDecimal.ZERO);
        c.getTotal().setValue(new BigDecimal("250"));
        String x12 = ask276("1234567893", JANE + "TRN*1*ABC~REF*1K*711406759~DTP*472*RD8*20110607-20110622~");
        assertTrue(x12.contains("~TRN*2*ABC~STC*P0:187*20130208**250~REF*1K*711406759~"), x12);
        assertTrue(x12.contains("~SVC*HC:90806*40*0****1~STC*P0:0*20130208~REF*FJ*1~"), x12);
    }
}
