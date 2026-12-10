// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IIdType;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.ExplanationOfBenefit;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.PaymentReconciliation;
import org.hl7.fhir.r4.model.Reference;

/**
 * What the staff of one insurance company may see: their own records and their own members.
 *
 * <ul>
 *   <li><b>Insurer records</b> ({@link #OWNED_TYPES}): only those addressed to or issued by this insurer
 *       (Coverage.payor, Claim / ClaimResponse / eligibility insurer, PaymentReconciliation.paymentIssuer).</li>
 *   <li><b>Members</b>: patients with this insurer's coverage (beneficiary, subscriber, policy holder), patients
 *       of claims and eligibility checks sent to it, and patients its staff added (meta.tag {@link #CREATED_BY}).
 *       Patients and their other data are limited to these.</li>
 *   <li><b>Shared directory</b> ({@link #SHARED_TYPES}): providers, facilities, plans and networks, readable by all.</li>
 * </ul>
 *
 * @param organization "Organization/{id}" of the insurer, or null when the token names none or it is not found
 *                     (the user then sees no insurer records and no patients)
 * @param patientIds   ids of the member patients
 */
public record InsurerAccess(String organization, Set<String> patientIds) {

	/** meta.tag system the portal puts on records an insurer adds; the code is the insurer's Organization reference. */
	public static final String CREATED_BY = "urn:fhir-portal:created-by";

	/** Insurer records: visible and writable only when they belong to the insurer. */
	public static final Set<String> OWNED_TYPES = Set.of("Coverage", "Claim", "ClaimResponse", "ExplanationOfBenefit",
			"CoverageEligibilityRequest", "CoverageEligibilityResponse", "PaymentReconciliation");

	/** Search parameter that limits a search of an insurer record type to one insurer (types that have one). */
	public static final Map<String, String> OWNER_SEARCH_PARAMS = Map.of("Coverage", "payor", "Claim", "insurer",
			"ClaimResponse", "insurer", "CoverageEligibilityResponse", "insurer", "PaymentReconciliation", "payment-issuer");

	/** Directory data shared by every insurer. */
	public static final Set<String> SHARED_TYPES = Stream.concat(SmartAuthorizationInterceptor.DIRECTORY_TYPES.stream(),
			Stream.of("OrganizationAffiliation")).collect(java.util.stream.Collectors.toUnmodifiableSet());

	/** A patient id that never exists: rules and searches need at least one id, and an empty list must match nothing. */
	static final String NO_MEMBERS = "no-members";

	public InsurerAccess {
		patientIds = patientIds == null ? Set.of() : Set.copyOf(patientIds);
	}

	/** The member patients as compartment owners (never empty). */
	public List<IIdType> compartmentOwners() {
		List<IIdType> out = new ArrayList<>();
		(patientIds.isEmpty() ? Set.of(NO_MEMBERS) : patientIds).forEach(id -> out.add(new IdType("Patient", id)));
		return out;
	}

	/** "Patient/1,Patient/2" for a search parameter, or the never-existing patient when there are no members. */
	public String patientReferences() {
		return String.join(",", compartmentOwners().stream().map(IIdType::getValue).toList());
	}

	/** "1,2" for {@code _id}. */
	public String patientIdList() {
		return patientIds.isEmpty() ? NO_MEMBERS : String.join(",", patientIds);
	}

	/** Whether an insurer record belongs to this insurer. Resources of other types: false. */
	public boolean owns(IBaseResource resource) {
		if (organization == null || resource == null) {
			return false;
		}
		List<Reference> owners;
		if (resource instanceof Coverage c) {
			owners = c.getPayor();
		} else if (resource instanceof Claim c) {
			owners = List.of(c.getInsurer());
		} else if (resource instanceof ClaimResponse c) {
			owners = List.of(c.getInsurer());
		} else if (resource instanceof ExplanationOfBenefit e) {
			owners = List.of(e.getInsurer());
		} else if (resource instanceof CoverageEligibilityRequest e) {
			owners = List.of(e.getInsurer());
		} else if (resource instanceof CoverageEligibilityResponse e) {
			owners = List.of(e.getInsurer());
		} else if (resource instanceof PaymentReconciliation p) {
			owners = List.of(p.getPaymentIssuer());
		} else {
			owners = List.of();
		}
		return owners.stream().anyMatch(r -> organization.equals(relative(r)));
	}

	/** "Organization/12" for a reference such as "http://host/fhir/Organization/12/_history/3"; null if none. */
	static String relative(Reference reference) {
		if (reference == null || !reference.hasReference()) {
			return null;
		}
		IdType id = new IdType(reference.getReference());
		return id.hasResourceType() && id.hasIdPart() ? id.getResourceType() + "/" + id.getIdPart() : null;
	}
}
