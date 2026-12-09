// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Reference;

/** Code systems, identifier systems and small builders shared by the payer code. */
public final class PayerFhir {

	private PayerFhir() {}

	/** Identifier systems for records that come from the payer database (the row's primary key). */
	public static final String ID_BASE = "urn:payerdb:";

	public static final String CS_CLAIM_TYPE = "http://terminology.hl7.org/CodeSystem/claim-type";
	public static final String CS_PROCESS_PRIORITY = "http://terminology.hl7.org/CodeSystem/processpriority";
	public static final String CS_ADJUDICATION = "http://terminology.hl7.org/CodeSystem/adjudication";
	public static final String CS_PAYEE_TYPE = "http://terminology.hl7.org/CodeSystem/payeetype";
	public static final String CS_PAYMENT_TYPE = "http://terminology.hl7.org/CodeSystem/ex-paymenttype";
	public static final String CS_SUBSCRIBER_RELATIONSHIP = "http://terminology.hl7.org/CodeSystem/subscriber-relationship";
	public static final String CS_COVERAGE_CLASS = "http://terminology.hl7.org/CodeSystem/coverage-class";
	public static final String CS_COPAY_TYPE = "http://terminology.hl7.org/CodeSystem/coverage-copay-type";
	public static final String CS_ORGANIZATION_TYPE = "http://terminology.hl7.org/CodeSystem/organization-type";
	public static final String CS_BENEFIT_TYPE = "http://terminology.hl7.org/CodeSystem/benefit-type";
	public static final String CS_BENEFIT_NETWORK = "http://terminology.hl7.org/CodeSystem/benefit-network";
	public static final String CS_X12_SERVICE_TYPE = "https://x12.org/codes/service-type-codes";
	public static final String CS_UNIT_TYPE = "http://terminology.hl7.org/CodeSystem/unit-type";
	public static final String CS_ICD10CM = "http://hl7.org/fhir/sid/icd-10-cm";
	public static final String CS_CPT = "http://www.ama-assn.org/go/cpt";
	public static final String CS_NOTE_TYPE = "http://hl7.org/fhir/note-type";
	/** Local codes of this platform (eligibility and adjudication reasons, plan categories). */
	public static final String CS_LOCAL = "urn:payerdb:codes";

	static final Set<String> ADJUDICATION_CODES =
			Set.of("submitted", "copay", "eligible", "deductible", "unallocdeduct", "eligpercent", "tax", "benefit");
	static final Set<String> COPAY_TYPES = Set.of("gpvisit", "spvisit", "emergency", "inpthosp", "televisit",
			"urgentcare", "copaypct", "copay", "deductible", "maxoutofpocket");
	static final Set<String> COVERAGE_CLASSES = Set.of("group", "subgroup", "plan", "subplan", "class", "subclass",
			"sequence", "rxbin", "rxpcn", "rxid", "rxgroup");
	static final Set<String> RELATIONSHIPS = Set.of("child", "parent", "spouse", "common", "other", "self", "injured");
	static final Set<String> ORG_TYPES =
			Set.of("prov", "dept", "team", "govt", "ins", "pay", "edu", "reli", "crs", "cg", "bus", "other");

	public static Identifier identifier(String kind, String value) {
		return new Identifier().setSystem(ID_BASE + kind).setValue(value);
	}

	/** Conditional reference to a payer-database record, resolved by the server inside the import transaction. */
	public static Reference ref(String resourceType, String kind, String id) {
		return new Reference(resourceType + "?identifier=" + ID_BASE + kind + "|" + id);
	}

	public static CodeableConcept code(String system, String code, String display) {
		CodeableConcept cc = new CodeableConcept();
		cc.addCoding(new Coding(system, code, display));
		if (display != null) {
			cc.setText(display);
		}
		return cc;
	}

	/** A code from {@code system} when it is one of {@code allowed}, otherwise a local code (keeps the value). */
	public static CodeableConcept codeIn(String system, Set<String> allowed, String code, String display) {
		if (code == null) {
			return null;
		}
		String c = code.trim();
		if (allowed.contains(c.toLowerCase(Locale.ROOT))) {
			return code(system, c.toLowerCase(Locale.ROOT), display);
		}
		return code(CS_LOCAL, c, display != null ? display : c);
	}

	/** Diagnosis codes: ICD-10-CM when they look like one, otherwise a local code. */
	public static CodeableConcept diagnosis(String code, String display) {
		if (code == null) {
			return null;
		}
		boolean icd10 = code.trim().toUpperCase(Locale.ROOT).matches("[A-TV-Z][0-9][0-9AB](\\.?[0-9A-Z]{1,4})?");
		return code(icd10 ? CS_ICD10CM : CS_LOCAL, code.trim(), display);
	}

	/** Procedure / service codes: CPT when 5 digits (or 4 digits + letter), otherwise a local code. */
	public static CodeableConcept service(String code, String display) {
		if (code == null) {
			return null;
		}
		boolean cpt = code.trim().matches("[0-9]{4}[0-9FTU]");
		return code(cpt ? CS_CPT : CS_LOCAL, code.trim(), display);
	}

	public static Money usd(BigDecimal amount) {
		return amount == null ? null : new Money().setValue(amount).setCurrency("USD");
	}
}
