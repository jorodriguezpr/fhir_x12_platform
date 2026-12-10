// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.List;
import java.util.TreeSet;
import java.util.function.Supplier;

import org.hl7.fhir.r4.model.IdType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ca.uhn.fhir.interceptor.api.Hook;
import ca.uhn.fhir.interceptor.api.Pointcut;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.InvalidTokenException;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;
import ca.uhn.fhir.rest.api.RestOperationTypeEnum;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.server.exceptions.AuthenticationException;
import ca.uhn.fhir.rest.server.interceptor.auth.AuthorizationInterceptor;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRule;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRuleBuilder;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRuleBuilderRuleOp;
import ca.uhn.fhir.rest.server.interceptor.auth.IAuthRuleTester;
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
 *   <li>The insurer role (default {@code fhir-insurer}): {@code user/} scopes limited to the insurer's own records
 *       and members ({@link InsurerAccess}); searches are narrowed to them by {@link SmartSearchNarrowingInterceptor}.</li>
 * </ul>
 */
public class SmartAuthorizationInterceptor extends AuthorizationInterceptor {

	private static final Logger ourLog = LoggerFactory.getLogger(SmartAuthorizationInterceptor.class);
	static final String PRINCIPAL_ATTRIBUTE = SmartAuthorizationInterceptor.class.getName() + ".principal";
	static final String INSURER_ACCESS_ATTRIBUTE = SmartAuthorizationInterceptor.class.getName() + ".insurer";

	/** Provider and plan directory resources, readable with patient read scopes (they hold no patient data). */
	static final List<String> DIRECTORY_TYPES = List.of("Organization", "Practitioner", "PractitionerRole", "Location",
			"HealthcareService", "InsurancePlan");

	private final SmartTokenValidator validator;
	private final InsurerMembership membership;

	public SmartAuthorizationInterceptor(SmartTokenValidator validator) {
		this(validator, null);
	}

	/** @param membership finds an insurer's members; null: insurer staff see no patient data */
	public SmartAuthorizationInterceptor(SmartTokenValidator validator, InsurerMembership membership) {
		super(PolicyEnum.DENY);
		this.validator = validator;
		this.membership = membership;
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
		return rulesFor(principal, principal.insurerStaff() ? insurerAccess(request, principal) : null);
	}

	/** The records and members an insurer's staff member may reach, worked out once per request. */
	InsurerAccess insurerAccess(RequestDetails request, SmartPrincipal principal) {
		Object cached = request.getUserData().get(INSURER_ACCESS_ATTRIBUTE);
		if (cached instanceof InsurerAccess a) {
			return a;
		}
		InsurerAccess access = membership == null ? new InsurerAccess(null, java.util.Set.of()) : membership.lookup(principal.insurer());
		request.getUserData().put(INSURER_ACCESS_ATTRIBUTE, access);
		return access;
	}

	/** After an insurer's staff changed something (new patient, coverage, claim...), its members are looked up again. */
	@Hook(Pointcut.SERVER_PROCESSING_COMPLETED_NORMALLY)
	public void forgetMembersAfterChange(RequestDetails request) {
		if (membership == null || request.getRequestType() == null || "GET".equals(request.getRequestType().name())) {
			return;
		}
		if (request.getUserData().get(PRINCIPAL_ATTRIBUTE) instanceof SmartPrincipal p && p.insurerStaff()) {
			membership.changed(p.insurer());
		}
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

	/** Builds the HAPI rules for one caller (not an insurer). Package-private for tests. */
	static List<IAuthRule> rulesFor(SmartPrincipal principal) {
		return rulesFor(principal, null);
	}

	/** Builds the HAPI rules for one caller; {@code insurer} limits user/ scopes to that insurer. Package-private for tests. */
	static List<IAuthRule> rulesFor(SmartPrincipal principal, InsurerAccess insurer) {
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
			boolean insurerScope = insurer != null && scope.context() == SmartScope.Context.USER;
			if (insurerScope) {
				anyAccess |= scope.read() || scope.search() || scope.canWrite();
				anyWrite |= scope.canWrite();
				addInsurerRules(rules, scope, label, insurer);
			} else if (scope.read() || scope.search()) {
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
			if (!insurerScope && scope.create()) {
				anyAccess = anyWrite = true;
				addRule(rules.allow(label + " create").create(), scope, patient);
			}
			if (!insurerScope && scope.update()) {
				anyAccess = anyWrite = true;
				addRule(rules.allow(label + " update").write(), scope, patient);
			}
			if (!insurerScope && scope.delete()) {
				anyAccess = anyWrite = true;
				addRule(rules.allow(label + " delete").delete(), scope, patient);
			}
			if (scope.create() && scope.context() != SmartScope.Context.PATIENT) {
				// Payer operations: submitting a claim or an eligibility request creates them.
				// Insurer staff: the answer must pass their read rules too (their own insurer's answer only).
				if (scope.allTypes() || "Claim".equals(scope.resourceType())) {
					var op = rules.allow("submit claim").operation().named("$submit").onType(org.hl7.fhir.r4.model.Claim.class);
					(insurerScope ? op.andRequireExplicitResponseAuthorization() : op.andAllowAllResponses()).andThen();
				}
				if (scope.allTypes() || "CoverageEligibilityRequest".equals(scope.resourceType())) {
					var op = rules.allow("submit eligibility request").operation().named("$submit")
							.onType(org.hl7.fhir.r4.model.CoverageEligibilityRequest.class);
					(insurerScope ? op.andRequireExplicitResponseAuthorization() : op.andAllowAllResponses()).andThen();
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

	/** user/ scope rules for insurer staff: see {@link InsurerAccess}. */
	private static void addInsurerRules(IAuthRuleBuilder rules, SmartScope scope, String label, InsurerAccess insurer) {
		if (scope.read() || scope.search()) {
			addInsurerOp(() -> rules.allow(label + " read (insurer)").read(), () -> rules.deny(label + " read: another insurer's record").read(),
					scope, insurer, false);
		}
		if (scope.create()) {
			addInsurerOp(() -> rules.allow(label + " create (insurer)").create(), () -> rules.deny(label + " create: another insurer's record").create(),
					scope, insurer, true);
		}
		if (scope.update()) {
			addInsurerOp(() -> rules.allow(label + " update (insurer)").write(), () -> rules.deny(label + " update: another insurer's record").write(),
					scope, insurer, false);
		}
		if (scope.delete()) {
			addInsurerOp(() -> rules.allow(label + " delete (insurer)").delete(), () -> rules.deny(label + " delete: another insurer's record").delete(),
					scope, insurer, false);
		}
	}

	/**
	 * Shared directory: any record. Insurer records: only its own (tester), others refused before the compartment
	 * rule could allow them. Everything else: in the compartment of a member. New patients may be created.
	 */
	private static void addInsurerOp(Supplier<IAuthRuleBuilderRuleOp> allow, Supplier<IAuthRuleBuilderRuleOp> deny,
			SmartScope scope, InsurerAccess insurer, boolean create) {
		IAuthRuleTester own = new OwnRecordTester(insurer);
		if (!scope.allTypes()) {
			String type = scope.resourceType();
			if (InsurerAccess.SHARED_TYPES.contains(type) || (create && "Patient".equals(type))) {
				allow.get().resourcesOfType(type).withAnyId().andThen();
			} else if (InsurerAccess.OWNED_TYPES.contains(type)) {
				allow.get().resourcesOfType(type).withAnyId().withTester(own).andThen();
			} else {
				allow.get().resourcesOfType(type).inCompartment("Patient", insurer.compartmentOwners()).andThen();
			}
			return;
		}
		for (String type : new TreeSet<>(InsurerAccess.SHARED_TYPES)) {
			allow.get().resourcesOfType(type).withAnyId().andThen();
		}
		for (String type : new TreeSet<>(InsurerAccess.OWNED_TYPES)) {
			allow.get().resourcesOfType(type).withAnyId().withTester(own).andThen();
		}
		for (String type : new TreeSet<>(InsurerAccess.OWNED_TYPES)) {
			deny.get().resourcesOfType(type).withAnyId().andThen();
		}
		if (create) {
			allow.get().resourcesOfType("Patient").withAnyId().andThen();
		}
		allow.get().allResources().inCompartment("Patient", insurer.compartmentOwners()).andThen();
	}

	/** Passes an insurer record only when it belongs to the insurer (checked again on every resource returned). */
	record OwnRecordTester(InsurerAccess insurer) implements IAuthRuleTester {
		@Override
		public boolean matches(RuleTestRequest request) {
			return request.resource == null || insurer.owns(request.resource);
		}

		@Override
		public boolean matchesOutput(RuleTestRequest request) {
			return request.resource == null || insurer.owns(request.resource);
		}

		@Override
		public String toString() {
			return "own records of " + insurer.organization();
		}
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
