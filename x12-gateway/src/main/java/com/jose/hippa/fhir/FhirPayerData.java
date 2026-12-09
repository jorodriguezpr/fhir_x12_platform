// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.fhir;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.AuditEvent;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.rest.client.api.IClientInterceptor;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import ca.uhn.fhir.rest.client.api.IHttpRequest;
import ca.uhn.fhir.rest.client.api.IHttpResponse;
import ca.uhn.fhir.rest.client.api.ServerValidationModeEnum;
import ca.uhn.fhir.rest.gclient.ReferenceClientParam;
import ca.uhn.fhir.rest.gclient.TokenClientParam;
import jakarta.annotation.PreDestroy;

import com.jose.hippa.config.GatewayProperties;

/** {@link PayerData} over the FHIR server's standard REST API, with the gateway's own access token. */
@Service
public class FhirPayerData implements PayerData {

    private static final Logger log = LoggerFactory.getLogger(FhirPayerData.class);
    private static final TokenClientParam SUBSCRIBER_ID = new TokenClientParam("subscriber-id");

    private final IGenericClient client;
    private final ExecutorService auditWriter = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "audit-writer");
        t.setDaemon(true);
        return t;
    });

    public FhirPayerData(GatewayProperties properties, TokenService tokens) {
        FhirContext ctx = FhirContext.forR4Cached();
        ctx.getRestfulClientFactory().setServerValidationMode(ServerValidationModeEnum.NEVER);
        ctx.getRestfulClientFactory().setSocketTimeout(properties.getFhir().getTimeoutSeconds() * 1000);
        ctx.getRestfulClientFactory().setConnectTimeout(5000);
        this.client = ctx.newRestfulGenericClient(properties.getFhir().getBaseUrl());
        this.client.registerInterceptor(new IClientInterceptor() {
            @Override
            public void interceptRequest(IHttpRequest request) {
                request.addHeader("Authorization", "Bearer " + tokens.systemToken());
                request.addHeader("Cache-Control", "no-cache");
            }

            @Override
            public void interceptResponse(IHttpResponse response) {
                // nothing to do
            }
        });
    }

    @Override
    public Optional<Organization> payer(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return Optional.empty();
        }
        Bundle b = client.search().forResource(Organization.class)
                .where(Organization.IDENTIFIER.exactly().code(identifier))
                .returnBundle(Bundle.class).execute();
        return resources(b, Organization.class).stream().filter(o -> !o.hasActive() || o.getActive()).findFirst();
    }

    @Override
    public Optional<Resource> provider(String npi) {
        if (npi == null || npi.isBlank()) {
            return Optional.empty();
        }
        Bundle p = client.search().forResource(Practitioner.class)
                .where(Practitioner.IDENTIFIER.exactly().systemAndCode(X12Fhir.NPI, npi)).returnBundle(Bundle.class).execute();
        Optional<Resource> practitioner = resources(p, Practitioner.class).stream().map(r -> (Resource) r).findFirst();
        if (practitioner.isPresent()) {
            return practitioner;
        }
        Bundle o = client.search().forResource(Organization.class)
                .where(Organization.IDENTIFIER.exactly().systemAndCode(X12Fhir.NPI, npi)).returnBundle(Bundle.class).execute();
        return resources(o, Organization.class).stream().map(r -> (Resource) r).findFirst();
    }

    @Override
    public List<Coverage> coverages(String memberId, String payerReference) {
        Map<String, Coverage> found = new LinkedHashMap<>();
        Bundle bySubscriberId = client.search().forResource(Coverage.class)
                .where(SUBSCRIBER_ID.exactly().code(memberId))
                .and(Coverage.PAYOR.hasId(payerReference)).count(50).returnBundle(Bundle.class).execute();
        Bundle byMemberId = client.search().forResource(Coverage.class)
                .where(Coverage.IDENTIFIER.exactly().code(memberId))
                .and(Coverage.PAYOR.hasId(payerReference)).count(50).returnBundle(Bundle.class).execute();
        for (Coverage c : resources(bySubscriberId, Coverage.class)) {
            found.put(c.getIdElement().toUnqualifiedVersionless().getValue(), c);
        }
        for (Coverage c : resources(byMemberId, Coverage.class)) {
            found.putIfAbsent(c.getIdElement().toUnqualifiedVersionless().getValue(), c);
        }
        return new ArrayList<>(found.values());
    }

    @Override
    public Patient patient(String reference) {
        return client.read().resource(Patient.class).withUrl(reference).execute();
    }

    @Override
    public CoverageEligibilityResponse submitEligibility(CoverageEligibilityRequest request) {
        Parameters in = new Parameters();
        in.addParameter().setName("resource").setResource(request);
        return client.operation().onType(CoverageEligibilityRequest.class).named("$submit")
                .withParameters(in).returnResourceType(CoverageEligibilityResponse.class).execute();
    }

    @Override
    public List<ClaimWithResponse> claims(String patientReference, String payerReference, String providerReference) {
        Bundle b = client.search().forResource(Claim.class)
                .where(Claim.PATIENT.hasId(patientReference))
                .and(Claim.INSURER.hasId(payerReference))
                .and(new ReferenceClientParam("provider").hasId(providerReference))
                .revInclude(ClaimResponse.INCLUDE_REQUEST)
                .count(100).returnBundle(Bundle.class).execute();
        Map<String, ClaimResponse> latest = new LinkedHashMap<>();
        for (ClaimResponse cr : resources(b, ClaimResponse.class)) {
            String claimRef = cr.getRequest().getReferenceElement().toUnqualifiedVersionless().getValue();
            ClaimResponse current = latest.get(claimRef);
            if (current == null || Comparator.nullsFirst(java.util.Date::compareTo).compare(current.getCreated(), cr.getCreated()) < 0) {
                latest.put(claimRef, cr);
            }
        }
        List<ClaimWithResponse> out = new ArrayList<>();
        for (Claim c : resources(b, Claim.class)) {
            out.add(new ClaimWithResponse(c, latest.get(c.getIdElement().toUnqualifiedVersionless().getValue())));
        }
        return out;
    }

    @Override
    public void audit(AuditEvent event) {
        auditWriter.submit(() -> {
            try {
                client.create().resource(event).execute();
            } catch (RuntimeException e) {
                log.warn("Audit event not stored: {}", e.getMessage());
            }
        });
    }

    @PreDestroy
    void shutdown() {
        auditWriter.shutdown();
    }

    private static <T extends IBaseResource> List<T> resources(Bundle bundle, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Bundle.BundleEntryComponent e : bundle.getEntry()) {
            if (type.isInstance(e.getResource())) {
                out.add(type.cast(e.getResource()));
            }
        }
        return out;
    }
}
