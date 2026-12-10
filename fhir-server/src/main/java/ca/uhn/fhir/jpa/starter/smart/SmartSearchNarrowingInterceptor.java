// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import ca.uhn.fhir.interceptor.api.Hook;
import ca.uhn.fhir.interceptor.api.Pointcut;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;
import ca.uhn.fhir.rest.api.RequestTypeEnum;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.server.interceptor.auth.AuthorizedList;
import ca.uhn.fhir.rest.server.interceptor.auth.SearchNarrowingInterceptor;

/**
 * For tokens that only have {@code patient/} scopes, adds the patient to every search, so a search
 * such as {@code GET /Coverage} returns that patient's coverage instead of being refused.
 * For insurer staff, limits every search to the insurer's own records and members ({@link InsurerAccess}),
 * so lists show only those instead of being refused because of other insurers' records.
 * Must be registered after {@link SmartAuthorizationInterceptor} has read the token.
 */
public class SmartSearchNarrowingInterceptor extends SearchNarrowingInterceptor {

	private final SmartAuthorizationInterceptor auth;

	public SmartSearchNarrowingInterceptor(SmartAuthorizationInterceptor auth) {
		this.auth = auth;
	}

	@Override
	protected AuthorizedList buildAuthorizedList(RequestDetails request) {
		SmartPrincipal principal;
		try {
			principal = auth.authenticate(request);
		} catch (RuntimeException e) {
			return null; // the authorization interceptor answers with 401
		}
		if (principal.admin() || principal.patientId() == null || principal.patientId().isBlank()) {
			return null;
		}
		boolean onlyPatientScopes = !principal.scopes().isEmpty()
				&& principal.scopes().stream().allMatch(s -> s.context() == SmartScope.Context.PATIENT);
		if (!onlyPatientScopes) {
			return null;
		}
		return new AuthorizedList().addCompartment("Patient/" + principal.patientId());
	}

	/** Adds the insurer, or its member patients, to a type-level search by insurer staff. */
	@Hook(Pointcut.SERVER_INCOMING_REQUEST_POST_PROCESSED)
	public void narrowInsurerSearch(RequestDetails request) {
		String type = request.getResourceName();
		boolean search = type != null && (request.getId() == null || !request.getId().hasIdPart())
				&& ((request.getRequestType() == RequestTypeEnum.GET && request.getOperation() == null)
						|| (request.getRequestType() == RequestTypeEnum.POST && "_search".equals(request.getOperation())));
		if (!search || InsurerAccess.SHARED_TYPES.contains(type)) {
			return;
		}
		SmartPrincipal principal;
		try {
			principal = auth.authenticate(request);
		} catch (RuntimeException e) {
			return; // the authorization interceptor answers with 401
		}
		if (!principal.insurerStaff()) {
			return;
		}
		InsurerAccess access = auth.insurerAccess(request, principal);
		String ownerParam = InsurerAccess.OWNER_SEARCH_PARAMS.get(type);
		String name;
		String value;
		if (ownerParam != null) {
			name = ownerParam;
			value = access.organization() != null ? access.organization() : "Organization/" + InsurerAccess.NO_MEMBERS;
		} else if ("Patient".equals(type)) {
			name = "_id";
			value = access.patientIdList();
		} else if (request.getFhirContext().getResourceDefinition(type).getSearchParam("patient") != null) {
			name = "patient";
			value = access.patientReferences();
		} else {
			return; // nothing to narrow by: the authorization rules refuse results outside the insurer's reach
		}
		// A repeated parameter is an AND, so a value the caller asked for only narrows further.
		Map<String, String[]> params = new LinkedHashMap<>(request.getParameters());
		String[] before = params.getOrDefault(name, new String[0]);
		String[] after = Arrays.copyOf(before, before.length + 1);
		after[before.length] = value;
		params.put(name, after);
		request.setParameters(params);
	}
}
