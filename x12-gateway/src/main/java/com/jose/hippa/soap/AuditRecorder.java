// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.soap;

import java.util.Date;
import java.util.List;

import org.hl7.fhir.r4.model.AuditEvent;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Reference;
import org.springframework.stereotype.Component;

import com.jose.hippa.fhir.PayerData;

/**
 * Writes one FHIR AuditEvent per CORE request into the FHIR store: which partner asked, which transaction
 * type, the CORE PayloadID, the outcome and the patients the answer was about. Never the X12 payload.
 */
@Component
public class AuditRecorder {

    private static final String DCM = "http://dicom.nema.org/resources/ontology/DCM";

    private final PayerData data;

    public AuditRecorder(PayerData data) {
        this.data = data;
    }

    public void record(String partner, String payloadType, String payloadId, String responseType, String errorCode,
                       List<String> patients) {
        AuditEvent e = new AuditEvent();
        e.setType(new Coding(DCM, "110112", "Query"));
        e.addSubtype(new Coding("urn:fhir-portal:x12-payload-type", payloadType == null ? "unknown" : payloadType, null));
        e.setAction(AuditEvent.AuditEventAction.E);
        e.setRecorded(new Date());
        boolean ok = "Success".equals(errorCode);
        e.setOutcome(ok ? AuditEvent.AuditEventOutcome._0 : AuditEvent.AuditEventOutcome._4);
        e.setOutcomeDesc(errorCode + (responseType == null ? "" : " / " + responseType));
        e.addAgent().setRequestor(true).setWho(new Reference().setDisplay(partner == null ? "unauthenticated" : partner))
                .setType(new CodeableConcept(new Coding("http://terminology.hl7.org/CodeSystem/v3-ParticipationType", "IRCP", "information recipient")));
        e.getSource().setObserver(new Reference().setDisplay("x12-gateway")).setSite("CAQH CORE real-time");
        if (payloadId != null && !payloadId.isBlank()) {
            e.addEntity().setName("PayloadID").setDescription(payloadId.length() > 64 ? payloadId.substring(0, 64) : payloadId);
        }
        for (String patient : patients) {
            e.addEntity().setWhat(new Reference(patient))
                    .setType(new Coding("http://terminology.hl7.org/CodeSystem/audit-entity-type", "1", "Person"));
        }
        data.audit(e);
    }
}
