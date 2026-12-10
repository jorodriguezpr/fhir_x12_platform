// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.Constants;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.param.ReferenceParam;
import ca.uhn.fhir.rest.param.TokenParam;
import ca.uhn.fhir.rest.server.exceptions.ResourceGoneException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;

/**
 * Works out an insurer's {@link InsurerAccess} from the FHIR store. Results are kept for a short time
 * ({@link #TTL_MILLIS}) and dropped as soon as the insurer's own staff change something.
 */
public class InsurerMembership {

	private static final Logger ourLog = LoggerFactory.getLogger(InsurerMembership.class);
	static final long TTL_MILLIS = 30_000;

	private final DaoRegistry daoRegistry;
	private final Map<String, Cached> cache = new ConcurrentHashMap<>();

	private record Cached(InsurerAccess access, long until) {}

	public InsurerMembership(DaoRegistry daoRegistry) {
		this.daoRegistry = daoRegistry;
	}

	/** The access of the insurer named by a token's insurer claim (null or blank: no insurer, so nothing). */
	public InsurerAccess lookup(String insurerClaim) {
		if (insurerClaim == null || insurerClaim.isBlank()) {
			return new InsurerAccess(null, Set.of());
		}
		Cached c = cache.get(insurerClaim);
		if (c != null && c.until() > System.currentTimeMillis()) {
			return c.access();
		}
		InsurerAccess access = load(insurerClaim.trim());
		cache.put(insurerClaim, new Cached(access, System.currentTimeMillis() + TTL_MILLIS));
		return access;
	}

	/** Forget the cached members of this insurer (its staff added or changed something). */
	public void changed(String insurerClaim) {
		if (insurerClaim != null) {
			cache.remove(insurerClaim);
		}
	}

	private InsurerAccess load(String claim) {
		String org = organization(claim);
		if (org == null) {
			ourLog.warn("Insurer {} named in an access token was not found: the user sees no patient data", claim);
			return new InsurerAccess(null, Set.of());
		}
		Set<String> members = new HashSet<>();
		ReferenceParam me = new ReferenceParam(org);
		for (IBaseResource r : search(Coverage.class, SearchParameterMap.newSynchronous(Coverage.SP_PAYOR, me))) {
			Coverage c = (Coverage) r;
			addPatient(members, c.getBeneficiary());
			addPatient(members, c.getSubscriber());
			addPatient(members, c.getPolicyHolder());
		}
		for (IBaseResource r : search(Claim.class, SearchParameterMap.newSynchronous(Claim.SP_INSURER, me))) {
			addPatient(members, ((Claim) r).getPatient());
		}
		for (IBaseResource r : search(CoverageEligibilityResponse.class,
				SearchParameterMap.newSynchronous(CoverageEligibilityResponse.SP_INSURER, me))) {
			addPatient(members, ((CoverageEligibilityResponse) r).getPatient());
		}
		for (IBaseResource r : search(Patient.class,
				SearchParameterMap.newSynchronous(Constants.PARAM_TAG, new TokenParam(InsurerAccess.CREATED_BY, org)))) {
			members.add(r.getIdElement().getIdPart());
		}
		return new InsurerAccess(org, members);
	}

	/** "Organization/{id}" for "Organization/{id}" or an identifier "system|value"; null if not exactly one. */
	private String organization(String claim) {
		if (claim.startsWith("Organization/")) {
			try {
				Organization o = daoRegistry.getResourceDao(Organization.class).read(new IdType(claim), new SystemRequestDetails());
				return "Organization/" + o.getIdElement().getIdPart();
			} catch (ResourceNotFoundException | ResourceGoneException e) {
				return null;
			}
		}
		int bar = claim.indexOf('|');
		TokenParam token = bar < 0 ? new TokenParam(claim) : new TokenParam(claim.substring(0, bar), claim.substring(bar + 1));
		List<IBaseResource> found = search(Organization.class, SearchParameterMap.newSynchronous(Organization.SP_IDENTIFIER, token));
		return found.size() == 1 ? "Organization/" + found.get(0).getIdElement().getIdPart() : null;
	}

	private List<IBaseResource> search(Class<? extends IBaseResource> type, SearchParameterMap map) {
		SystemRequestDetails rd = new SystemRequestDetails();
		rd.addHeader(Constants.HEADER_CACHE_CONTROL, Constants.CACHE_CONTROL_NO_CACHE);
		return daoRegistry.getResourceDao(type).search(map, rd).getAllResources();
	}

	private static void addPatient(Set<String> members, Reference ref) {
		String rel = InsurerAccess.relative(ref);
		if (rel != null && rel.startsWith("Patient/")) {
			members.add(rel.substring("Patient/".length()));
		}
	}
}
