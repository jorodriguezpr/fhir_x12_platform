// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IIdType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.IntegerType;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.StringType;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.annotation.Operation;
import ca.uhn.fhir.rest.annotation.OperationParam;
import ca.uhn.fhir.rest.api.server.IBundleProvider;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.param.ReferenceParam;
import ca.uhn.fhir.rest.server.exceptions.InvalidRequestException;
import ca.uhn.fhir.rest.server.exceptions.ResourceGoneException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;

/**
 * Payer operations on top of the standard FHIR REST API.
 *
 * <ul>
 *   <li>{@code POST [base]/Claim/$submit}: the operation defined in FHIR R4 core. Input: Parameters with
 *       {@code resource} = the Claim (or a Bundle whose first entry is the Claim). Stores the claim,
 *       adjudicates it against its focal Coverage and returns the stored ClaimResponse.</li>
 *   <li>{@code POST [base]/CoverageEligibilityRequest/$submit}: same pattern for eligibility (270/271
 *       style). Returns the stored CoverageEligibilityResponse.</li>
 *   <li>{@code POST [base]/$import-payer-data}: loads the payer database into the FHIR store (admin only).</li>
 * </ul>
 */
public class PayerOperationsProvider {

	private final DaoRegistry daoRegistry;
	private final PayerImportService importService;

	public PayerOperationsProvider(DaoRegistry daoRegistry, PayerImportService importService) {
		this.daoRegistry = daoRegistry;
		this.importService = importService;
	}

	@Operation(name = "$submit", type = Claim.class, idempotent = false)
	public ClaimResponse submitClaim(
			@OperationParam(name = "resource", min = 1, max = 1) IBaseResource resource, RequestDetails request) {
		Claim claim = unwrap(resource, Claim.class);
		require(claim.hasPatient(), "Claim.patient is required");
		require(claim.hasInsurer(), "Claim.insurer is required");
		require(claim.hasProvider(), "Claim.provider is required");
		require(claim.hasType() && claim.hasUse(), "Claim.type and Claim.use are required");
		require(!claim.getInsurance().isEmpty(), "Claim.insurance (with the coverage to bill) is required");
		RequestDetails system = new SystemRequestDetails();
		mustExist(claim.getPatient(), "Patient", system);
		mustExist(claim.getInsurer(), "Organization", system);
		mustExist(claim.getProvider(), null, system);
		if (!claim.hasCreated()) {
			claim.setCreated(new Date());
		}
		if (!claim.hasStatus()) {
			claim.setStatus(Claim.ClaimStatus.ACTIVE);
		}
		claim.setId((String) null);
		IIdType claimId = dao(Claim.class).create(claim, system).getId();
		claim.setId(claimId);

		Claim.InsuranceComponent focal = claim.getInsurance().stream().filter(Claim.InsuranceComponent::getFocal)
				.findFirst().orElse(claim.getInsuranceFirstRep());
		Coverage coverage = focal.hasCoverage() && focal.getCoverage().hasReference()
				? readOrNull(Coverage.class, focal.getCoverage(), system)
				: null;
		ClaimResponse response = ClaimAdjudicator.adjudicate(claim, coverage, new Date());
		IIdType responseId = dao(ClaimResponse.class).create(response, system).getId();
		response.setId(responseId);
		return response;
	}

	@Operation(name = "$submit", type = CoverageEligibilityRequest.class, idempotent = false)
	public CoverageEligibilityResponse submitEligibility(
			@OperationParam(name = "resource", min = 1, max = 1) IBaseResource resource, RequestDetails request) {
		CoverageEligibilityRequest req = unwrap(resource, CoverageEligibilityRequest.class);
		require(req.hasPatient(), "CoverageEligibilityRequest.patient is required");
		require(req.hasInsurer(), "CoverageEligibilityRequest.insurer is required");
		RequestDetails system = new SystemRequestDetails();
		mustExist(req.getPatient(), "Patient", system);
		mustExist(req.getInsurer(), "Organization", system);
		if (req.getPurpose().isEmpty()) {
			req.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.VALIDATION);
		}
		if (!req.hasCreated()) {
			req.setCreated(new Date());
		}
		if (!req.hasStatus()) {
			req.setStatus(CoverageEligibilityRequest.EligibilityRequestStatus.ACTIVE);
		}
		req.setId((String) null);
		IIdType reqId = dao(CoverageEligibilityRequest.class).create(req, system).getId();
		req.setId(reqId);

		List<Coverage> coverages = new ArrayList<>();
		for (CoverageEligibilityRequest.InsuranceComponent ins : req.getInsurance()) {
			if (ins.hasCoverage() && ins.getCoverage().hasReference()) {
				Coverage c = readOrNull(Coverage.class, ins.getCoverage(), system);
				if (c != null) {
					coverages.add(c);
				}
			}
		}
		if (req.getInsurance().isEmpty()) {
			// No coverage named: look up the patient's coverages with this insurer.
			SearchParameterMap map = SearchParameterMap.newSynchronous()
					.add(Coverage.SP_BENEFICIARY, new ReferenceParam(req.getPatient().getReferenceElement().toUnqualifiedVersionless().getValue()))
					.add(Coverage.SP_PAYOR, new ReferenceParam(req.getInsurer().getReferenceElement().toUnqualifiedVersionless().getValue()));
			IBundleProvider found = dao(Coverage.class).search(map, system);
			for (IBaseResource r : found.getResources(0, 50)) {
				coverages.add((Coverage) r);
			}
		}
		Date now = new Date();
		BenefitLookup.Benefits benefits = new BenefitLookup(daoRegistry)
				.lookup(coverages, EligibilityEvaluator.serviceDate(req, now), system);
		CoverageEligibilityResponse response = EligibilityEvaluator.evaluate(req, coverages, benefits, now);
		IIdType responseId = dao(CoverageEligibilityResponse.class).create(response, system).getId();
		response.setId(responseId);
		return response;
	}

	@Operation(name = "$import-payer-data", idempotent = false)
	public Parameters importPayerData(RequestDetails request) {
		PayerImportService.Result result = importService.importAll();
		Parameters out = new Parameters();
		for (Map.Entry<String, Integer> e : result.counts().entrySet()) {
			out.addParameter().setName("imported").addPart().setName("type").setValue(new StringType(e.getKey()));
			out.getParameter().get(out.getParameter().size() - 1).addPart().setName("count").setValue(new IntegerType(e.getValue()));
		}
		// Conditional creates: 201 = a new record, 200 = it was already in the FHIR store and was left as it is.
		int created = 0;
		int existing = 0;
		for (Bundle.BundleEntryComponent e : result.transactionResponse().getEntry()) {
			String status = e.getResponse().getStatus();
			if (status != null && status.startsWith("201")) {
				created++;
			} else if (status != null && status.startsWith("200")) {
				existing++;
			}
		}
		out.addParameter("created", new IntegerType(created));
		out.addParameter("existing", new IntegerType(existing));
		return out;
	}

	// ------------------------------------------------------------------ helpers
	private <T extends Resource> T unwrap(IBaseResource resource, Class<T> type) {
		if (type.isInstance(resource)) {
			return type.cast(resource);
		}
		if (resource instanceof Bundle b && !b.getEntry().isEmpty() && type.isInstance(b.getEntryFirstRep().getResource())) {
			return type.cast(b.getEntryFirstRep().getResource());
		}
		throw new InvalidRequestException("Parameter 'resource' must be a " + type.getSimpleName()
				+ " (or a Bundle whose first entry is one)");
	}

	private static void require(boolean ok, String message) {
		if (!ok) {
			throw new InvalidRequestException(message);
		}
	}

	@SuppressWarnings("unchecked")
	private <T extends IBaseResource> IFhirResourceDao<T> dao(Class<T> type) {
		return daoRegistry.getResourceDao(type);
	}

	private void mustExist(Reference ref, String expectedType, RequestDetails system) {
		IdType id = new IdType(ref.getReference());
		if (!id.hasResourceType() || !id.hasIdPart()) {
			throw new InvalidRequestException("Reference '" + ref.getReference() + "' must be a literal reference such as Patient/123");
		}
		if (expectedType != null && !expectedType.equals(id.getResourceType())) {
			throw new InvalidRequestException("Reference '" + ref.getReference() + "' must point to a " + expectedType);
		}
		try {
			daoRegistry.getResourceDao(id.getResourceType()).read(id.toUnqualifiedVersionless(), system);
		} catch (ResourceNotFoundException | ResourceGoneException e) {
			throw new InvalidRequestException("Referenced resource " + id.toUnqualifiedVersionless().getValue() + " does not exist");
		}
	}

	private <T extends IBaseResource> T readOrNull(Class<T> type, Reference ref, RequestDetails system) {
		try {
			return dao(type).read(new IdType(ref.getReference()).toUnqualifiedVersionless(), system);
		} catch (ResourceNotFoundException | ResourceGoneException | IllegalArgumentException e) {
			return null;
		}
	}
}
