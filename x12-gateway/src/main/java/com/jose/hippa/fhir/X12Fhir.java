// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.fhir;

import java.util.Map;

/**
 * How X12 identifiers and codes are stored in FHIR. The same conventions are documented in the FHIR
 * platform's docs/PLATFORM.md ("X12 gateway").
 */
public final class X12Fhir {

    private X12Fhir() {}

    // ------------------------------------------------------------------ identifier systems
    public static final String NPI = "http://hl7.org/fhir/sid/us-npi";
    /** US employer / taxpayer identification number (NM108 = FI). */
    public static final String TIN = "urn:oid:2.16.840.1.113883.4.4";
    /** Payer identification (NM108 = PI). */
    public static final String PAYER_ID = "urn:fhir-portal:payer-id";
    /** Electronic transmitter identification number (NM108 = 46). */
    public static final String ETIN = "urn:fhir-portal:etin";
    /** A member's own unique id on the card (Coverage.identifier, type MB); Coverage.subscriberId is the policy's id. */
    public static final String MEMBER_ID = "urn:fhir-portal:member-id";
    /** Provider's patient control / account number (REF*EJ), on Claim.identifier. */
    public static final String PATIENT_CONTROL_NUMBER = "urn:fhir-portal:patient-control-number";
    /** Clearinghouse trace number (REF*D9), on Claim.identifier. */
    public static final String CLEARINGHOUSE_TRACE = "urn:fhir-portal:clearinghouse-trace";
    /** Payer claim control number (REF*1K), on ClaimResponse.identifier. */
    public static final String PAYER_CLAIM_CONTROL_NUMBER = "urn:fhir-portal:payer-claim-control-number";

    // ------------------------------------------------------------------ code systems
    public static final String X12_SERVICE_TYPE = "https://x12.org/codes/service-type-codes";
    public static final String X12_TIME_PERIOD = "https://x12.org/codes/time-period-qualifiers";
    public static final String X12_CLAIM_STATUS_CATEGORY = "https://x12.org/codes/claim-status-category-codes";
    public static final String X12_CLAIM_STATUS = "https://x12.org/codes/claim-status-codes";
    public static final String X12_ENTITY = "https://x12.org/codes/entity-identifier-codes";
    public static final String CPT = "http://www.ama-assn.org/go/cpt";
    public static final String REVENUE_CODE = "https://www.nubc.org/CodeSystem/RevenueCodes";
    public static final String TYPE_OF_BILL = "https://www.nubc.org/CodeSystem/TypeOfBill";
    public static final String SUPPORTING_INFO_TYPE = "http://hl7.org/fhir/us/carin-bb/CodeSystem/C4BBSupportingInfoType";
    public static final String COVERAGE_CLASS = "http://terminology.hl7.org/CodeSystem/coverage-class";
    public static final String BENEFIT_TYPE = "http://terminology.hl7.org/CodeSystem/benefit-type";
    public static final String ADJUDICATION = "http://terminology.hl7.org/CodeSystem/adjudication";
    public static final String V2_IDENTIFIER_TYPE = "http://terminology.hl7.org/CodeSystem/v2-0203";

    // ------------------------------------------------------------------ extensions
    /**
     * X12 claim status (277 STC01) on a ClaimResponse or ClaimResponse.item: sub-extensions {@code category},
     * {@code status} and optional {@code entity} (valueCoding in the X12 code systems above).
     */
    public static final String EXT_CLAIM_STATUS = "urn:fhir-portal:StructureDefinition/x12-claim-status";
    /** Provider's line item control number (REF*6R on the claim, REF*FJ in a 277), on Claim.item. */
    public static final String EXT_LINE_ITEM_CONTROL_NUMBER = "urn:fhir-portal:StructureDefinition/line-item-control-number";

    /** Identifier system for an NM108 qualifier (PI, FI, XX, 46, MI, II, SV); null when unknown. */
    public static String systemFor(String nm108) {
        return QUALIFIERS.get(nm108);
    }

    private static final Map<String, String> QUALIFIERS = Map.of(
            "PI", PAYER_ID, "FI", TIN, "XX", NPI, "46", ETIN, "MI", MEMBER_ID, "II", MEMBER_ID);

    /** SVC01-1 product/service id qualifier -> code system. */
    public static String serviceSystem(String qualifier) {
        return switch (qualifier) {
            case "HC", "HP" -> CPT;
            case "NU" -> REVENUE_CODE;
            default -> "urn:x12:product-service-id:" + qualifier;
        };
    }

    /** Code system -> SVC01-1 qualifier. */
    public static String serviceQualifier(String system) {
        if (REVENUE_CODE.equals(system)) {
            return "NU";
        }
        if (system != null && system.startsWith("urn:x12:product-service-id:")) {
            return system.substring("urn:x12:product-service-id:".length());
        }
        return "HC";
    }
}
