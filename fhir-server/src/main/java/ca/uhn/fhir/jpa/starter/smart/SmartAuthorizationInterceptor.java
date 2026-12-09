// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.List;

import org.hl7.fhir.r4.model.IdType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.InvalidTokenException;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;
import ca.uhn.fhir.rest.api.RestOperationTypeEnum;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.server.exceptions.AuthenticationException;
import ca.uhn.fhir.rest.server.interceptor.auth.AuthorizationInterceptor;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRule;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRuleBuilder;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRuleBuilderRuleOp;
import ca.uhn.fhir.rest.server.interceptor.auth.PolicyEnum;
import ca.uhn.fhir.rest.server.interceptor.auth.RuleBuilder;

/**
 * Applies SMART on FHIR scopes to every FHIR request.
 *
 * <ul>
 *   <li>No token, or an invalid one: 401, except for {@code GET /metadata}.</li>
 *   <li>{@code user/} and {@code system/} scopes: the listed resource types and permissions.</li>
 *   <li>{@code patient/} scopes: only data in the compartment of the patient named in the token.</li>
 *   <li>The admin role (default {@code fhir-admin}): everything, including {@code $import-payer-data}.</li>
 * </ul>
 */
public class SmartAuthorizationInterceptor extends AuthorizationInterceptor {

	private static final Logger ourLog = LoggerFactory.getLogger(SmartAuthorizationInterceptor.class);
	static final String PRINCIPAL_ATTRIBUTE = SmartAuthorizationInterceptor.class.getName() + ".principal";

	/** Provider and plan directory resources, readable with patient read scopes (they hold no patient data). */
	static final List<String> DIRECTORY_TYPES = List.of("Organization", "Practitioner", "PractitionerRole", "Location",
			"HealthcareService", "InsurancePlan");

	private final SmartTokenValidator validator;

	public SmartAuthorizationInterceptor(SmartTokenValidator validator) {
		super(PolicyEnum.DENY);
		this.validator = validator;
	}

	/** The caller of this request, or null when the request had no valid token. */
	public static SmartPrincipal principal(RequestDetails request) {
		Object p = request.getUserData().get(PRINCIPAL_ATTRIBUTE);
		return p instanceof SmartPrincipal sp ? sp : null;
	}

	@Override
	public List<IAuthRule> buildRuleList(RequestDetails request) {
		if (request.getRestOperationType() == RestOperationTypeEnum.METADATA) {
			return new RuleBuilder().allow("capability statement").metadata().build();
		}
		SmartPrincipal principal = authenticate(request);
		return rulesFor(principal);
	}

	SmartPrincipal authenticate(RequestDetails request) {
		Object cached = request.getUserData().get(PRINCIPAL_ATTRIBUTE);
		if (cached instanceof SmartPrincipal sp) {
			return sp;
		}
		String header = request.getHeader("Authorization");
		if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
			throw unauthorized("A bearer access token is required");
		}
		try {
			SmartPrincipal principal = validator.validate(header.substring(7).trim());
			request.getUserData().put(PRINCIPAL_ATTRIBUTE, principal);
			return principal;
		} catch (InvalidTokenException e) {
			ourLog.info("Rejected access token: {}", e.getMessage());
			throw unauthorized("The access token is not valid");
		}
	}

	private static AuthenticationException unauthorized(String message) {
		AuthenticationException e = new AuthenticationException(message);
		e.addAuthenticateHeaderForRealm("fhir");
		return e;
	}

	/** Builds the HAPI rules for one caller. Package-private for tests. */
	static List<IAuthRule> rulesFor(SmartPrincipal principal) {
		IAuthRuleBuilder rules = new RuleBuilder();
		rules.allow("capability statement").metadata().andThen();

		if (principal.admin()) {
			return rules.allowAll("admin role").build();
		}

		boolean anyWrite = false;
		boolean anyAccess = false;
		for (SmartScope scope : principal.scopes()) {
			if (scope.context() == SmartScope.Context.PATIENT && (principal.patientId() == null || principal.patientId().isBlank())) {
				continue; // a patient scope without a patient in the token gives nothing
			}
			IdType patient = scope.context() == SmartScope.Context.PATIENT
					? new IdType("Patient", principal.patientId())
					: null;
			String label = scope.context().name().toLowerCase() + "/" + scope.resourceType();
			if (scope.read() || scope.search()) {
				anyAccess = true;
				addRule(rules.allow(label + " read").read(), scope, patient);
				if (patient != null) {
					// Directory data is not about the patient but is needed to show their records
					// (who the insurer is, who the doctor is), so patient read scopes may read it too.
					for (String type : DIRECTORY_TYPES) {
						if (scope.allTypes() || scope.resourceType().equals(type)) {
							rules.allow(label + " directory").read().resourcesOfType(type).withAnyId().andThen();
						}
					}
				}
			}
			if (scope.create()) {
				anyAccess = anyWrite = true;
				addRule(rules.allow(label + " create").create(), scope, patient);
			}
			if (scope.update()) {
				anyAccess = anyWrite = true;
				addRule(rules.allow(label + " update").write(), scope, patient);
			}
			if (scope.delete()) {
				anyAccess = anyWrite = true;
				addRule(rules.allow(label + " delete").delete(), scope, patient);
			}
			if (scope.create() && scope.context() != SmartScope.Context.PATIENT) {
				// Payer operations: submitting a claim or an eligibility request creates them.
				if (scope.allTypes() || "Claim".equals(scope.resourceType())) {
					rules.allow("submit claim").operation().named("$submit").onType(org.hl7.fhir.r4.model.Claim.class).andAllowAllResponses().andThen();
				}
				if (scope.allTypes() || "CoverageEligibilityRequest".equals(scope.resourceType())) {
					rules.allow("submit eligibility request").operation().named("$submit")
							.onType(org.hl7.fhir.r4.model.CoverageEligibilityRequest.class).andAllowAllResponses().andThen();
				}
			}
		}
		if (anyAccess) {
			rules.allow("transaction / batch").transaction().withAnyOperation().andApplyNormalRules().andThen();
			rules.allow("validate").operation().named("$validate").onAnyType().andAllowAllResponses().andThen();
			rules.allow("validate instance").operation().named("$validate").onAnyInstance().andAllowAllResponses().andThen();
		}
		if (anyWrite) {
			rules.allow("patch").patch().allRequests().andThen();
		}
		return rules.denyAll("not allowed by the token's scopes").build();
	}

	private static void addRule(IAuthRuleBuilderRuleOp op, SmartScope scope, IdType patient) {
		if (scope.allTypes()) {
			if (patient != null) {
				op.allResources().inCompartment("Patient", patient).andThen();
			} else {
				op.allResources().withAnyId().andThen();
			}
		} else if (patient != null) {
			op.resourcesOfType(scope.resourceType()).inCompartment("Patient", patient).andThen();
		} else {
			op.resourcesOfType(scope.resourceType()).withAnyId().andThen();
		}
	}
}
