// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.server.interceptor.auth.AuthorizedList;
import ca.uhn.fhir.rest.server.interceptor.auth.SearchNarrowingInterceptor;

/**
 * For tokens that only have {@code patient/} scopes, adds the patient to every search, so a search
 * such as {@code GET /Coverage} returns that patient's coverage instead of being refused.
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
}
