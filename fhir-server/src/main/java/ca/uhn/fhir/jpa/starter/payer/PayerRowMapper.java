// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.Annotation;
import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.SimpleQuantity;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.UnsignedIntType;

/**
 * Turns rows of the payer database (Elegibility) into FHIR R4 resources. References between the
 * records are conditional ({@code Patient?identifier=urn:payerdb:patient|1051}) so the server links
 * them to whatever ids the resources have in the FHIR store.
 */
public final class PayerRowMapper {

	private PayerRowMapper() {}

	// ---------------------------------------------------------------- Organization
	public static Organization organization(Row r) {
		Organization o = new Organization();
		o.addIdentifier(identifier("organization", r.str("payor_id")));
		if (r.has("identifier_value")) {
			o.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		o.setActive(!Boolean.FALSE.equals(r.bool("active")));
		o.setName(r.str("organization_name"));
		CodeableConcept type = codeIn(CS_ORGANIZATION_TYPE, ORG_TYPES, r.str("organization_type_code"),
				r.str("organization_type_display"));
		if (type != null) {
			o.addType(type);
		}
		if (r.has("alias_names")) {
			for (String alias : r.str("alias_names").split("[,;]")) {
				if (!alias.isBlank()) {
					o.addAlias(alias.trim());
				}
			}
		}
		Address a = address(r.str("address_street"), r.str("address_city"), r.str("address_state"),
				r.str("address_postal_code"), r.has("address_country") ? r.str("address_country") : "US");
		if (a != null) {
			o.addAddress(a);
		}
		telecom(r.str("phone"), ContactPoint.ContactPointSystem.PHONE, o.getTelecom());
		telecom(r.str("email"), ContactPoint.ContactPointSystem.EMAIL, o.getTelecom());
		telecom(r.str("website"), ContactPoint.ContactPointSystem.URL, o.getTelecom());
		if (r.has("contact_name") || r.has("contact_phone") || r.has("contact_email")) {
			Organization.OrganizationContactComponent c = o.addContact();
			if (r.has("contact_name")) {
				c.setName(new HumanName().setText(r.str("contact_name")));
			}
			if (r.has("contact_title")) {
				c.setPurpose(new CodeableConcept().setText(r.str("contact_title")));
			}
			telecom(r.str("contact_phone"), ContactPoint.ContactPointSystem.PHONE, c.getTelecom());
			telecom(r.str("contact_email"), ContactPoint.ContactPointSystem.EMAIL, c.getTelecom());
		}
		return o;
	}

	// ---------------------------------------------------------------- Practitioner
	public static Practitioner practitioner(Row r) {
		Practitioner p = new Practitioner();
		p.addIdentifier(identifier("practitioner", r.str("practitioner_id")));
		if (r.has("identifier_value")) {
			p.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		p.setActive(!Boolean.FALSE.equals(r.bool("active")));
		HumanName name = p.addName().setFamily(r.str("family_name"));
		addGiven(name, r.str("given_names"));
		if (r.has("prefix")) {
			name.addPrefix(r.str("prefix"));
		}
		telecom(r.str("phone"), ContactPoint.ContactPointSystem.PHONE, p.getTelecom());
		telecom(r.str("fax"), ContactPoint.ContactPointSystem.FAX, p.getTelecom());
		telecom(r.str("email"), ContactPoint.ContactPointSystem.EMAIL, p.getTelecom());
		if (r.has("qualification_code")) {
			Practitioner.PractitionerQualificationComponent q = p.addQualification();
			q.setCode(code(CS_LOCAL, r.str("qualification_code"), r.str("qualification_display")));
			if (r.has("qualification_issuer")) {
				q.setIssuer(new Reference().setDisplay(r.str("qualification_issuer")));
			}
			if (r.date("qualification_start_date") != null || r.date("qualification_end_date") != null) {
				q.setPeriod(new Period().setStart(r.date("qualification_start_date")).setEnd(r.date("qualification_end_date")));
			}
		}
		if (r.has("specialty_code")) {
			// FHIR R4 has no Practitioner.specialty (that is PractitionerRole); kept as a qualification.
			p.addQualification().setCode(code(CS_LOCAL, r.str("specialty_code"), r.str("specialty_display")));
		}
		if (r.has("communication_language")) {
			p.addCommunication(new CodeableConcept().setText(r.str("communication_language")));
		}
		return p;
	}

	// ---------------------------------------------------------------- Patient
	public static Patient patient(Row r) {
		Patient p = new Patient();
		p.addIdentifier(identifier("patient", r.str("patient_id")));
		if (r.has("identifier_value") && !r.str("identifier_value").equals(r.str("patient_id"))) {
			p.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		p.setActive(!Boolean.FALSE.equals(r.bool("active")));
		HumanName name = p.addName().setFamily(r.str("family_name"));
		addGiven(name, r.str("given_names"));
		p.setGender(gender(r.str("gender")));
		if (r.date("birth_date") != null) {
			p.setBirthDateElement(new DateType(r.date("birth_date")));
		}
		if (r.date("deceased_datetime") != null) {
			p.setDeceased(new DateTimeType(r.date("deceased_datetime")));
		}
		telecom(r.str("phone"), ContactPoint.ContactPointSystem.PHONE, p.getTelecom());
		telecom(r.str("email"), ContactPoint.ContactPointSystem.EMAIL, p.getTelecom());
		Address a = address(r.str("street_address"), r.str("city"), r.str("state_province"), r.str("postal_code"),
				r.str("country"));
		if (a != null) {
			p.addAddress(a);
		}
		if (r.has("marital_status_code")) {
			p.setMaritalStatus(code("http://terminology.hl7.org/CodeSystem/v3-MaritalStatus", r.str("marital_status_code"),
					r.str("marital_status_display")));
		}
		if (r.has("emergency_contact_name") || r.has("emergency_contact_phone")) {
			Patient.ContactComponent c = p.addContact();
			c.setName(new HumanName().setText(r.str("emergency_contact_name")));
			telecom(r.str("emergency_contact_phone"), ContactPoint.ContactPointSystem.PHONE, c.getTelecom());
			if (r.has("emergency_contact_relationship")) {
				c.addRelationship(new CodeableConcept().setText(r.str("emergency_contact_relationship")));
			}
		}
		if (r.has("preferred_language")) {
			p.addCommunication().setLanguage(new CodeableConcept().setText(r.str("preferred_language"))).setPreferred(true);
		}
		if (r.has("managing_organization")) {
			p.setManagingOrganization(ref("Organization", "organization", stripType(r.str("managing_organization"))));
		}
		if (r.has("general_practitioner")) {
			p.addGeneralPractitioner(ref("Practitioner", "practitioner", stripType(r.str("general_practitioner"))));
		}
		return p;
	}

	// ---------------------------------------------------------------- Coverage
	/**
	 * @param costs rows of coverage_cost_to_beneficiary for this coverage
	 * @param holderIsPatient whether policy_holder_id is a patient (otherwise an organization)
	 */
	public static Coverage coverage(Row r, List<Row> costs, boolean holderIsPatient) {
		Coverage c = new Coverage();
		c.addIdentifier(identifier("coverage", r.str("coverage_id")));
		if (r.has("identifier_value")) {
			c.addIdentifier()
					.setSystem(r.has("identifier_system") ? r.str("identifier_system") : ID_BASE + "member")
					.setValue(r.str("identifier_value"));
		}
		c.setStatus(Coverage.CoverageStatus.fromCode(validOr(r.str("status"), "active",
				"active", "cancelled", "draft", "entered-in-error")));
		if (r.has("type_code")) {
			c.setType(code(CS_LOCAL, r.str("type_code"), r.has("type_display") ? r.str("type_display") : r.str("type_code")));
		}
		c.setBeneficiary(ref("Patient", "patient", r.str("beneficiary_patient_id")));
		if (r.has("subscriber_id")) {
			c.setSubscriber(ref("Patient", "patient", r.str("subscriber_id")));
		}
		if (r.has("subscriber_id_number")) {
			c.setSubscriberId(r.str("subscriber_id_number"));
		}
		if (r.has("policy_holder_id")) {
			c.setPolicyHolder(holderIsPatient
					? ref("Patient", "patient", r.str("policy_holder_id"))
					: ref("Organization", "organization", r.str("policy_holder_id")));
		}
		c.addPayor(ref("Organization", "organization", r.str("payor_id")));
		if (r.date("period_start") != null || r.date("period_end") != null) {
			c.setPeriod(new Period().setStartElement(dateTime(r, "period_start")).setEndElement(dateTime(r, "period_end")));
		}
		CodeableConcept rel = codeIn(CS_SUBSCRIBER_RELATIONSHIP, RELATIONSHIPS, r.str("relationship_code"),
				r.str("relationship_display"));
		if (rel != null) {
			c.setRelationship(rel);
		}
		if (r.has("dependent_number")) {
			c.setDependent(r.str("dependent_number"));
		}
		if (r.has("plan_class_value")) {
			String classType = r.has("plan_class_type") ? r.str("plan_class_type").toLowerCase(Locale.ROOT) : "plan";
			c.addClass_()
					.setType(codeIn(CS_COVERAGE_CLASS, COVERAGE_CLASSES, classType, null))
					.setValue(r.str("plan_class_value"))
					.setName(r.str("plan_class_name"));
		}
		if (r.has("network")) {
			c.setNetwork(r.str("network"));
		}
		if (r.integer("order_preference") != null && r.integer("order_preference") > 0) {
			c.setOrder(r.integer("order_preference"));
		}
		if (r.has("copay_type") && r.dec("copay_value") != null) {
			Coverage.CostToBeneficiaryComponent cost = c.addCostToBeneficiary();
			String t = r.str("copay_type").toLowerCase(Locale.ROOT);
			cost.setType(codeIn(CS_COPAY_TYPE, COPAY_TYPES, t, r.str("copay_type")));
			if (t.contains("pct") || t.contains("coinsurance")) {
				cost.setValue(new SimpleQuantity().setValue(r.dec("copay_value")).setUnit("%")
						.setSystem("http://unitsofmeasure.org").setCode("%"));
			} else {
				cost.setValue(usd(r.dec("copay_value")));
			}
		}
		for (Row k : costs) {
			Coverage.CostToBeneficiaryComponent cost = c.addCostToBeneficiary();
			if (k.has("cost_type")) {
				cost.setType(codeIn(CS_COPAY_TYPE, COPAY_TYPES, k.str("cost_type"), k.str("cost_type_display")));
			}
			if (k.dec("value_amount") != null) {
				cost.setValue(usd(k.dec("value_amount")));
			} else if (k.dec("value_percentage") != null) {
				cost.setValue(new SimpleQuantity().setValue(k.dec("value_percentage")).setUnit("%")
						.setSystem("http://unitsofmeasure.org").setCode("%"));
			} else {
				cost.setValue(usd(BigDecimal.ZERO));
			}
			if (k.has("exception_type")) {
				Coverage.ExemptionComponent ex = cost.addException()
						.setType(new CodeableConcept().setText(k.str("exception_type")));
				if (k.date("exception_period_start") != null || k.date("exception_period_end") != null) {
					ex.setPeriod(new Period().setStartElement(dateTime(k, "exception_period_start"))
							.setEndElement(dateTime(k, "exception_period_end")));
				}
			}
		}
		return c;
	}

	// ---------------------------------------------------------------- CoverageEligibilityRequest
	public static CoverageEligibilityRequest eligibilityRequest(Row r, List<Row> items) {
		CoverageEligibilityRequest q = new CoverageEligibilityRequest();
		q.addIdentifier(identifier("eligibility-request", r.str("eligibility_request_id")));
		if (r.has("identifier_value")) {
			q.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		q.setStatus(CoverageEligibilityRequest.EligibilityRequestStatus.fromCode(
				validOr(r.str("status"), "active", "active", "cancelled", "draft", "entered-in-error")));
		q.setPriority(code(CS_PROCESS_PRIORITY,
				validOr(r.str("priority"), "normal", "stat", "normal", "deferred"), null));
		String purposes = r.has("purpose") ? r.str("purpose") : "validation";
		for (String p : purposes.split("[,|;\\s]+")) {
			String code = validOr(p.toLowerCase(Locale.ROOT), null, "auth-requirements", "benefits", "discovery", "validation");
			if (code != null) {
				q.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.fromCode(code));
			}
		}
		if (q.getPurpose().isEmpty()) {
			q.addPurpose(CoverageEligibilityRequest.EligibilityRequestPurpose.VALIDATION);
		}
		q.setPatient(ref("Patient", "patient", r.str("patient_id")));
		if (r.date("serviced_period_start") != null || r.date("serviced_period_end") != null) {
			q.setServiced(new Period().setStartElement(dateTime(r, "serviced_period_start"))
					.setEndElement(dateTime(r, "serviced_period_end")));
		} else if (r.date("serviced_date") != null) {
			q.setServiced(new DateType(r.date("serviced_date")));
		}
		q.setCreated(r.date("created_date"));
		if (r.has("enterer_id")) {
			q.setEnterer(ref("Practitioner", "practitioner", r.str("enterer_id")));
		}
		if (r.has("provider_id")) {
			q.setProvider(ref("Practitioner", "practitioner", r.str("provider_id")));
		}
		q.setInsurer(ref("Organization", "organization", r.str("insurer_id")));
		if (r.has("coverage_id")) {
			CoverageEligibilityRequest.InsuranceComponent ins = q.addInsurance()
					.setFocal(!Boolean.FALSE.equals(r.bool("is_focal")))
					.setCoverage(ref("Coverage", "coverage", r.str("coverage_id")));
			if (r.has("business_arrangement")) {
				ins.setBusinessArrangement(r.str("business_arrangement"));
			}
		}
		for (Row i : items) {
			CoverageEligibilityRequest.DetailsComponent d = q.addItem();
			if (i.has("category_code")) {
				d.setCategory(code(CS_LOCAL, i.str("category_code"), i.str("category_display")));
			}
			if (i.has("product_or_service_code")) {
				d.setProductOrService(service(i.str("product_or_service_code"), i.str("product_or_service_display")));
			}
			if (i.has("modifier_code")) {
				d.addModifier(code(CS_LOCAL, i.str("modifier_code"), null));
			}
			if (i.has("provider_id")) {
				d.setProvider(ref("Practitioner", "practitioner", i.str("provider_id")));
			}
			if (i.integer("quantity") != null) {
				d.setQuantity(new SimpleQuantity().setValue(i.integer("quantity")));
			}
			if (i.dec("unit_price") != null) {
				d.setUnitPrice(usd(i.dec("unit_price")));
			}
			if (i.has("diagnosis_code")) {
				d.addDiagnosis().setDiagnosis(diagnosis(i.str("diagnosis_code"), i.str("diagnosis_display")));
			}
		}
		return q;
	}

	// ---------------------------------------------------------------- CoverageEligibilityResponse
	/** @param requestPurpose purpose of the request this answers (FHIR requires it on the response too) */
	public static CoverageEligibilityResponse eligibilityResponse(Row r, String requestPurpose, List<Row> benefits) {
		CoverageEligibilityResponse s = new CoverageEligibilityResponse();
		s.addIdentifier(identifier("eligibility-response", r.str("response_id")));
		if (r.has("identifier_value")) {
			s.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		s.setStatus(CoverageEligibilityResponse.EligibilityResponseStatus.fromCode(
				validOr(r.str("status"), "active", "active", "cancelled", "draft", "entered-in-error")));
		String purposes = requestPurpose != null ? requestPurpose : "validation";
		for (String p : purposes.split("[,|;\\s]+")) {
			String code = validOr(p.toLowerCase(Locale.ROOT), null, "auth-requirements", "benefits", "discovery", "validation");
			if (code != null) {
				s.addPurpose(CoverageEligibilityResponse.EligibilityResponsePurpose.fromCode(code));
			}
		}
		if (s.getPurpose().isEmpty()) {
			s.addPurpose(CoverageEligibilityResponse.EligibilityResponsePurpose.VALIDATION);
		}
		s.setPatient(ref("Patient", "patient", r.str("patient_id")));
		if (r.date("service_date") != null) {
			s.setServiced(new DateType(r.date("service_date")));
		}
		s.setCreated(r.date("created_date"));
		if (r.has("requestor_id")) {
			s.setRequestor(ref("Practitioner", "practitioner", r.str("requestor_id")));
		}
		if (r.has("request_id")) {
			s.setRequest(ref("CoverageEligibilityRequest", "eligibility-request", r.str("request_id")));
		}
		s.setOutcome(Enumerations.RemittanceOutcome.fromCode(
				validOr(r.str("outcome"), "complete", "queued", "complete", "error", "partial")));
		if (r.has("disposition")) {
			s.setDisposition(r.str("disposition"));
		}
		s.setInsurer(ref("Organization", "organization", r.str("insurer_id")));
		if (r.has("preauth_ref")) {
			s.setPreAuthRef(r.str("preauth_ref"));
		}
		if (r.has("coverage_id")) {
			CoverageEligibilityResponse.InsuranceComponent ins = s.addInsurance()
					.setCoverage(ref("Coverage", "coverage", r.str("coverage_id")));
			if (r.bool("is_eligible") != null) {
				ins.setInforce(r.bool("is_eligible"));
			}
			if (r.date("eligible_from") != null || r.date("eligible_until") != null) {
				ins.setBenefitPeriod(new Period().setStartElement(dateTime(r, "eligible_from"))
						.setEndElement(dateTime(r, "eligible_until")));
			}
			for (Row b : benefits) {
				ins.addItem(benefitItem(b, r));
			}
		}
		return s;
	}

	private static CoverageEligibilityResponse.ItemsComponent benefitItem(Row b, Row response) {
		CoverageEligibilityResponse.ItemsComponent item = new CoverageEligibilityResponse.ItemsComponent();
		// ces-1: an item has a category or a product/service code, not both
		if (b.has("product_or_service_code")) {
			item.setProductOrService(service(b.str("product_or_service_code"), b.str("product_or_service_display")));
		} else {
			item.setCategory(code(CS_LOCAL, b.has("category_code") ? b.str("category_code") : "medical", null));
		}
		if (b.bool("is_excluded") != null) {
			item.setExcluded(b.bool("is_excluded"));
		}
		if (b.bool("is_in_network") != null) {
			item.setNetwork(code(CS_BENEFIT_NETWORK, b.bool("is_in_network") ? "in" : "out",
					b.bool("is_in_network") ? "In Network" : "Out of Network"));
		}
		if (b.bool("authorization_required") != null) {
			item.setAuthorizationRequired(b.bool("authorization_required"));
		}
		if (b.has("authorization_reason")) {
			item.setDescription(b.str("authorization_reason"));
		} else if (b.has("exclusion_reason")) {
			item.setDescription(b.str("exclusion_reason"));
		}
		if (b.dec("copay_amount") != null) {
			item.addBenefit().setType(code(CS_BENEFIT_TYPE, "copay", "Copayment per service"))
					.setAllowed(usd(b.dec("copay_amount")));
		}
		if (b.dec("copay_percentage") != null) {
			item.addBenefit().setType(code(CS_BENEFIT_TYPE, "copay-percent", "Copayment Percent per service"))
					.setAllowed(new UnsignedIntType(b.dec("copay_percentage").intValue()));
		}
		if (b.dec("deductible_month") != null) {
			CoverageEligibilityResponse.BenefitComponent d = item.addBenefit()
					.setType(code(CS_BENEFIT_TYPE, "deductible", "Deductible"))
					.setAllowed(usd(b.dec("deductible_month")));
			if (b.dec("deductible_remaining") != null) {
				d.setUsed(usd(b.dec("deductible_month").subtract(b.dec("deductible_remaining")).max(BigDecimal.ZERO)));
			}
		}
		if (b.dec("out_of_pocket_max") != null) {
			CoverageEligibilityResponse.BenefitComponent o = item.addBenefit()
					.setType(code(CS_LOCAL, "out-of-pocket-max", "Out-of-pocket maximum"))
					.setAllowed(usd(b.dec("out_of_pocket_max")));
			if (b.dec("out_of_pocket_used") != null) {
				o.setUsed(usd(b.dec("out_of_pocket_used")));
			}
		}
		return item;
	}

	// ---------------------------------------------------------------- Claim
	/**
	 * @param providerType "Practitioner" or "Organization" (what provider_id points to)
	 * @param items rows of claim_item for this claim, in item order
	 */
	public static Claim claim(Row r, String providerType, List<Row> items) {
		Claim c = new Claim();
		c.addIdentifier(identifier("claim", r.str("claim_id")));
		if (r.has("identifier_value")) {
			c.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		c.setStatus(Claim.ClaimStatus.fromCode(validOr(r.str("status"), "active", "active", "cancelled", "draft", "entered-in-error")));
		c.setType(code(CS_CLAIM_TYPE, validOr(r.str("type_code"), "professional",
				"institutional", "oral", "pharmacy", "professional", "vision"), null));
		if (r.has("subtype_code")) {
			c.setSubType(code(CS_LOCAL, r.str("subtype_code"), null));
		}
		c.setUse(Claim.Use.fromCode(validOr(r.str("use"), "claim", "claim", "preauthorization", "predetermination")));
		c.setPatient(ref("Patient", "patient", r.str("patient_id")));
		if (r.date("billable_period_start") != null || r.date("billable_period_end") != null) {
			c.setBillablePeriod(new Period().setStartElement(dateTime(r, "billable_period_start"))
					.setEndElement(dateTime(r, "billable_period_end")));
		}
		c.setCreated(r.date("created_date"));
		c.setInsurer(ref("Organization", "organization", r.str("insurer_id")));
		c.setProvider("Organization".equals(providerType)
				? ref("Organization", "organization", r.str("provider_id"))
				: ref("Practitioner", "practitioner", r.str("provider_id")));
		c.setPriority(code(CS_PROCESS_PRIORITY, validOr(r.str("priority_code"), "normal", "stat", "normal", "deferred"), null));
		if (r.has("related_preauth_id")) {
			c.addRelated().setClaim(ref("Claim", "claim", r.str("related_preauth_id")))
					.setRelationship(code("http://terminology.hl7.org/CodeSystem/ex-relatedclaimrelationship", "prior", "Prior Claim"));
		}
		if (r.has("facility_id")) {
			// Claim.facility is a Location; the payer database stores facilities as organizations.
			c.setFacility(new Reference().setDisplay("Facility " + r.str("facility_id"))
					.setIdentifier(identifier("organization", r.str("facility_id"))));
		}
		int diagnosisSeq = 0;
		Map<String, Integer> diagnosisSeqByCode = new LinkedHashMap<>();
		if (r.has("primary_diagnosis_code")) {
			diagnosisSeq++;
			c.addDiagnosis().setSequence(diagnosisSeq)
					.setDiagnosis(diagnosis(r.str("primary_diagnosis_code"), r.str("primary_diagnosis_display")))
					.addType(code("http://terminology.hl7.org/CodeSystem/ex-diagnosistype", "principal", "Principal Diagnosis"));
			diagnosisSeqByCode.put(r.str("primary_diagnosis_code"), diagnosisSeq);
		}
		Claim.InsuranceComponent ins = c.addInsurance().setSequence(1).setFocal(true);
		if (r.has("coverage_id")) {
			ins.setCoverage(ref("Coverage", "coverage", r.str("coverage_id")));
		} else {
			ins.setCoverage(new Reference().setDisplay("No coverage on file for this patient and insurer"));
		}
		if (r.has("authorization_ref")) {
			ins.addPreAuthRef(r.str("authorization_ref"));
		}
		if (r.date("accident_date") != null) {
			Claim.AccidentComponent acc = c.getAccident().setDateElement(new DateType(r.date("accident_date")));
			if (r.has("accident_type")) {
				String t = r.str("accident_type").toLowerCase(Locale.ROOT);
				String code = switch (t) {
					case "auto" -> "MVA";
					case "workplace" -> "WPA";
					case "school" -> "SCHOOL";
					case "sport", "sports" -> "SPT";
					default -> null;
				};
				acc.setType(code != null
						? code("http://terminology.hl7.org/CodeSystem/v3-ActCode", code, null)
						: code(CS_LOCAL, t, null));
			}
		}
		int seq = 0;
		for (Row i : items) {
			seq++;
			Claim.ItemComponent item = c.addItem().setSequence(seq);
			item.setProductOrService(service(i.str("product_or_service_code"), i.str("product_or_service_display")));
			if (i.has("modifier_code")) {
				item.addModifier(code(CS_LOCAL, i.str("modifier_code"), null));
			}
			if (i.integer("quantity") != null) {
				item.setQuantity(new SimpleQuantity().setValue(i.integer("quantity")));
			}
			if (i.dec("unit_price") != null) {
				item.setUnitPrice(usd(i.dec("unit_price")));
			}
			if (i.dec("factor") != null) {
				item.setFactor(i.dec("factor"));
			}
			BigDecimal net = i.dec("net_amount");
			if (net == null && i.dec("unit_price") != null) {
				BigDecimal q = i.integer("quantity") == null ? BigDecimal.ONE : new BigDecimal(i.integer("quantity"));
				BigDecimal f = i.dec("factor") == null ? BigDecimal.ONE : i.dec("factor");
				net = i.dec("unit_price").multiply(q).multiply(f);
			}
			if (net != null) {
				item.setNet(usd(net));
			}
			if (i.date("service_start_date") != null || i.date("service_end_date") != null) {
				item.setServiced(new Period().setStartElement(dateTime(i, "service_start_date"))
						.setEndElement(dateTime(i, "service_end_date")));
			} else if (i.date("service_date") != null) {
				item.setServiced(new DateType(i.date("service_date")));
			}
			if (i.has("location_code")) {
				item.setLocation(code("https://www.cms.gov/Medicare/Coding/place-of-service-codes", i.str("location_code"), null));
			}
			if (i.has("diagnosis_code")) {
				Integer ds = diagnosisSeqByCode.get(i.str("diagnosis_code"));
				if (ds == null) {
					diagnosisSeq++;
					ds = diagnosisSeq;
					c.addDiagnosis().setSequence(ds).setDiagnosis(diagnosis(i.str("diagnosis_code"), null));
					diagnosisSeqByCode.put(i.str("diagnosis_code"), ds);
				}
				item.addDiagnosisSequence(ds);
			}
			if (i.has("body_site_code")) {
				item.setBodySite(code(CS_LOCAL, i.str("body_site_code"), i.str("body_site_display")));
			}
			if (i.has("sub_site_code")) {
				item.addSubSite(code(CS_LOCAL, i.str("sub_site_code"), null));
			}
		}
		if (r.dec("total_amount") != null) {
			c.setTotal(usd(r.dec("total_amount")));
		}
		return c;
	}

	// ---------------------------------------------------------------- ClaimResponse
	/**
	 * @param itemSeqByClaimItem maps claim_item.item_sequence (a table-wide number) to the item's position in its claim
	 */
	public static ClaimResponse claimResponse(Row r, List<Row> adjudications, List<Row> totals, List<Row> notes,
			List<Row> errors, Map<Integer, Integer> itemSeqByClaimItem) {
		ClaimResponse s = new ClaimResponse();
		s.addIdentifier(identifier("claim-response", r.str("response_id")));
		if (r.has("identifier_value")) {
			s.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		s.setStatus(ClaimResponse.ClaimResponseStatus.fromCode(
				validOr(r.str("status"), "active", "active", "cancelled", "draft", "entered-in-error")));
		s.setType(code(CS_CLAIM_TYPE, validOr(r.str("type_code"), "professional",
				"institutional", "oral", "pharmacy", "professional", "vision"), null));
		s.setUse(ClaimResponse.Use.fromCode(validOr(r.str("use"), "claim", "claim", "preauthorization", "predetermination")));
		s.setPatient(ref("Patient", "patient", r.str("patient_id")));
		s.setCreated(r.date("created_date"));
		s.setInsurer(ref("Organization", "organization", r.str("insurer_id")));
		if (r.has("requestor_id")) {
			s.setRequestor(ref("Practitioner", "practitioner", r.str("requestor_id")));
		}
		s.setRequest(ref("Claim", "claim", r.str("claim_id")));
		String outcome = validOr(r.str("outcome"), "complete", "queued", "complete", "error", "partial");
		s.setOutcome(ClaimResponse.RemittanceOutcome.fromCode(outcome));
		if (r.has("disposition")) {
			s.setDisposition(r.str("disposition"));
		}
		if (r.has("preauth_ref")) {
			s.setPreAuthRef(r.str("preauth_ref"));
			if (r.date("preauth_period_start") != null || r.date("preauth_period_end") != null) {
				s.setPreAuthPeriod(new Period().setStartElement(dateTime(r, "preauth_period_start"))
						.setEndElement(dateTime(r, "preauth_period_end")));
			}
		}
		if (r.has("payee_type_code")) {
			s.setPayeeType(codeIn(CS_PAYEE_TYPE, java.util.Set.of("subscriber", "provider", "other"),
					r.str("payee_type_code"), null));
		}
		// items: one per claim item, each with all its adjudications
		Map<Integer, ClaimResponse.ItemComponent> items = new LinkedHashMap<>();
		for (Row a : adjudications) {
			Integer raw = a.integer("item_sequence");
			int seq = raw == null ? 1 : itemSeqByClaimItem.getOrDefault(raw, raw);
			ClaimResponse.ItemComponent item = items.computeIfAbsent(seq, k -> s.addItem().setItemSequence(k));
			ClaimResponse.AdjudicationComponent adj = item.addAdjudication();
			adj.setCategory(codeIn(CS_ADJUDICATION, ADJUDICATION_CODES, a.has("adjudication_category") ? a.str("adjudication_category") : "submitted", null));
			if (a.has("reason_code")) {
				adj.setReason(code(CS_LOCAL, a.str("reason_code"), a.str("reason_display")));
			}
			if (a.dec("amount") != null) {
				adj.setAmount(usd(a.dec("amount")));
			}
			if (a.dec("percentage") != null) {
				adj.setValue(a.dec("percentage"));
			}
		}
		for (Row t : totals) {
			if (t.dec("total_amount") == null) {
				continue;
			}
			s.addTotal().setCategory(codeIn(CS_ADJUDICATION, ADJUDICATION_CODES, t.has("total_category") ? t.str("total_category") : "submitted", null))
					.setAmount(usd(t.dec("total_amount")));
		}
		if (r.dec("payment_amount") != null) {
			ClaimResponse.PaymentComponent pay = s.getPayment();
			// ex-paymenttype: complete | partial (the payer database stored "payment")
			pay.setType(code(CS_PAYMENT_TYPE, "partial".equals(outcome) ? "partial" : "complete", null));
			pay.setAmount(usd(r.dec("payment_amount")));
			if (r.date("payment_date") != null) {
				pay.setDateElement(new DateType(r.date("payment_date")));
			}
			if (r.dec("payment_adjustment") != null) {
				pay.setAdjustment(usd(r.dec("payment_adjustment")));
			}
			if (r.has("payment_adjustment_reason")) {
				pay.setAdjustmentReason(new CodeableConcept().setText(r.str("payment_adjustment_reason")));
			}
			if (r.has("payment_identifier")) {
				pay.setIdentifier(identifier("payment", r.str("payment_identifier")));
			}
		}
		for (Row n : notes) {
			ClaimResponse.NoteComponent note = s.addProcessNote();
			if (n.integer("note_sequence") != null) {
				note.setNumber(n.integer("note_sequence"));
			}
			String type = validOr(n.str("note_type"), null, "display", "print", "printoper");
			if (type != null) {
				note.setType(Enumerations.NoteType.fromCode(type));
			}
			note.setText(n.has("note_text") ? n.str("note_text") : "-");
		}
		for (Row e : errors) {
			ClaimResponse.ErrorComponent err = s.addError();
			err.setCode(code(CS_LOCAL, e.has("error_code") ? e.str("error_code") : "error", e.str("error_display")));
			Integer raw = e.integer("item_sequence");
			if (raw != null) {
				err.setItemSequence(itemSeqByClaimItem.getOrDefault(raw, raw));
			}
		}
		return s;
	}

	// ---------------------------------------------------------------- Observation
	public static Observation observation(Row r) {
		Observation o = new Observation();
		o.addIdentifier(identifier("observation", r.str("observation_id")));
		if (r.has("identifier_value")) {
			o.addIdentifier().setSystem(r.str("identifier_system")).setValue(r.str("identifier_value"));
		}
		o.setStatus(Observation.ObservationStatus.fromCode(validOr(r.has("status") ? r.str("status").toLowerCase(Locale.ROOT) : null,
				"final", "registered", "preliminary", "final", "amended", "corrected", "cancelled", "entered-in-error", "unknown")));
		if (r.has("category_code")) {
			o.addCategory(code("http://terminology.hl7.org/CodeSystem/observation-category", r.str("category_code"),
					r.str("category_display")));
		}
		o.setCode(code("http://loinc.org", r.str("observation_code"), r.str("observation_display")));
		if (r.has("subject_reference")) {
			o.setSubject(subjectRef(r.str("subject_reference")));
		}
		if (r.has("performer_reference")) {
			o.addPerformer(subjectRef(r.str("performer_reference")));
		}
		if (r.date("effective_datetime") != null) {
			o.setEffective(new DateTimeType(r.date("effective_datetime")));
		}
		if (r.dec("value_quantity") != null) {
			Quantity q = new Quantity().setValue(r.dec("value_quantity"));
			if (r.has("value_unit")) {
				q.setUnit(r.str("value_unit"));
			}
			o.setValue(q);
		} else if (r.has("value_code")) {
			o.setValue(new CodeableConcept().setText(r.str("value_code")));
		} else if (r.has("value_string")) {
			o.setValue(new StringType(r.str("value_string")));
		}
		if (r.has("interpretation_code")) {
			o.addInterpretation(code("http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation",
					r.str("interpretation_code"), null));
		}
		if (r.dec("ref_range_low") != null || r.dec("ref_range_high") != null) {
			Observation.ObservationReferenceRangeComponent rr = o.addReferenceRange();
			if (r.dec("ref_range_low") != null) {
				rr.setLow(new SimpleQuantity().setValue(r.dec("ref_range_low")).setUnit(r.str("ref_range_low_unit")));
			}
			if (r.dec("ref_range_high") != null) {
				rr.setHigh(new SimpleQuantity().setValue(r.dec("ref_range_high")).setUnit(r.str("ref_range_high_unit")));
			}
		}
		if (r.has("method_code")) {
			o.setMethod(code(CS_LOCAL, r.str("method_code"), r.str("method_display")));
		}
		if (r.has("comments")) {
			o.addNote(new Annotation().setText(r.str("comments")));
		}
		return o;
	}

	// ---------------------------------------------------------------- helpers
	/** Observation references are stored as "Patient/1051"; turn them into payer-database references. */
	private static Reference subjectRef(String stored) {
		int slash = stored.indexOf('/');
		if (slash > 0) {
			String type = stored.substring(0, slash);
			String id = stored.substring(slash + 1);
			String kind = switch (type) {
				case "Patient" -> "patient";
				case "Practitioner" -> "practitioner";
				case "Organization" -> "organization";
				default -> null;
			};
			if (kind != null) {
				return ref(type, kind, id);
			}
		}
		return new Reference().setDisplay(stored);
	}

	private static String stripType(String v) {
		int slash = v.indexOf('/');
		return slash >= 0 ? v.substring(slash + 1) : v;
	}

	static String validOr(String value, String fallback, String... allowed) {
		if (value != null) {
			for (String a : allowed) {
				if (a.equalsIgnoreCase(value.trim())) {
					return a;
				}
			}
		}
		return fallback;
	}

	private static DateTimeType dateTime(Row r, String column) {
		return r.date(column) == null ? null : new DateTimeType(r.date(column), ca.uhn.fhir.model.api.TemporalPrecisionEnum.DAY);
	}

	private static Enumerations.AdministrativeGender gender(String g) {
		if (g == null) {
			return Enumerations.AdministrativeGender.UNKNOWN;
		}
		return switch (g.trim().toLowerCase(Locale.ROOT)) {
			case "male", "m" -> Enumerations.AdministrativeGender.MALE;
			case "female", "f" -> Enumerations.AdministrativeGender.FEMALE;
			case "other", "o" -> Enumerations.AdministrativeGender.OTHER;
			default -> Enumerations.AdministrativeGender.UNKNOWN;
		};
	}

	private static void addGiven(HumanName name, String given) {
		if (given == null) {
			return;
		}
		for (String g : given.trim().split("\\s+")) {
			name.addGiven(g);
		}
	}

	private static Address address(String street, String city, String state, String postal, String country) {
		if (street == null && city == null && state == null && postal == null) {
			return null;
		}
		Address a = new Address();
		if (street != null) {
			a.addLine(street);
		}
		a.setCity(city).setState(state).setPostalCode(postal).setCountry(country);
		return a;
	}

	private static void telecom(String value, ContactPoint.ContactPointSystem system, List<ContactPoint> list) {
		if (value != null) {
			list.add(new ContactPoint().setSystem(system).setValue(value));
		}
	}

}
