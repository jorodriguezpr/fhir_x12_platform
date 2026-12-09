// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.context.FhirContext;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.CS_COPAY_TYPE;
import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.CS_COVERAGE_CLASS;
import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.CS_LOCAL;
import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.CS_SUBSCRIBER_RELATIONSHIP;
import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.code;
import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.usd;

/**
 * Applies a feed row to a Patient and a Coverage. Only the fields the eligibility table carries are written (the
 * insurer's data wins for those); everything else on an existing resource, such as notes or contacts added in the
 * portal, is kept.
 */
public final class FeedMapper {

	private FeedMapper() {}

	/** Tag on every resource a feed maintains; the code is the source name. */
	public static final String TAG_SYSTEM = "urn:eligibility-feed";

	/** The patient's contract number; the same identifier the portal shows and searches. */
	public static final String CONTRACT_SYSTEM = "urn:fhir-portal:contract";

	/** The platform's member id on a Coverage (the X12 gateway answers with it as the member's own id). */
	public static final String MEMBER_ID_SYSTEM = "urn:fhir-portal:member-id";

	private static final String CS_IDENTIFIER_TYPE = "http://terminology.hl7.org/CodeSystem/v2-0203";
	private static final Set<String> FEED_COST_TYPES = Set.of("gpvisit", "spvisit", "emergency", "deductible");

	/** Identifier system of a member id: the patient, and the member id on the coverage. */
	public static String memberSystem(String source) {
		return TAG_SYSTEM + ":" + source + ":member";
	}

	/** Identifier system of one coverage (member id and plan code). */
	public static String coverageSystem(String source) {
		return TAG_SYSTEM + ":" + source + ":coverage";
	}

	public static String identifierValue(DomainResource r, String system) {
		List<Identifier> ids = r instanceof Patient p ? p.getIdentifier()
				: r instanceof Coverage c ? c.getIdentifier() : List.of();
		return ids.stream().filter(i -> system.equals(i.getSystem())).map(Identifier::getValue).findFirst().orElse(null);
	}

	public static void applyPatient(Patient p, FeedRow r, String source) {
		tag(p, source);
		replaceIdentifier(p.getIdentifier(), memberSystem(source), r.memberId(), "MB", "Member Number");
		if (r.contractNo() != null) {
			p.getIdentifier().removeIf(i -> CONTRACT_SYSTEM.equals(i.getSystem()));
			p.addIdentifier().setSystem(CONTRACT_SYSTEM).setValue(r.contractNo());
		}
		p.setActive(true);
		HumanName name = new HumanName().setUse(HumanName.NameUse.OFFICIAL).setFamily(r.lastName()).addGiven(r.firstName());
		if (r.middleName() != null) {
			name.addGiven(r.middleName());
		}
		if (r.nameSuffix() != null) {
			name.addSuffix(r.nameSuffix());
		}
		p.getName().clear();
		p.addName(name);
		p.setGender(r.gender());
		p.setBirthDateElement(new DateType(r.birthDate().toString()));
		if (r.addressLine1() != null || r.city() != null || r.postalCode() != null) {
			Address a = new Address().setUse(Address.AddressUse.HOME).setType(Address.AddressType.BOTH);
			if (r.addressLine1() != null) {
				a.addLine(r.addressLine1());
			}
			if (r.addressLine2() != null) {
				a.addLine(r.addressLine2());
			}
			a.setCity(r.city()).setState(r.state()).setPostalCode(r.postalCode()).setCountry("US");
			p.getAddress().clear();
			p.addAddress(a);
		}
		if (r.phone() != null) {
			p.getTelecom().removeIf(t -> t.getSystem() == ContactPoint.ContactPointSystem.PHONE);
			p.addTelecom().setSystem(ContactPoint.ContactPointSystem.PHONE).setUse(ContactPoint.ContactPointUse.HOME)
					.setValue(r.phone());
		}
		if (r.email() != null) {
			p.getTelecom().removeIf(t -> t.getSystem() == ContactPoint.ContactPointSystem.EMAIL);
			p.addTelecom().setSystem(ContactPoint.ContactPointSystem.EMAIL).setUse(ContactPoint.ContactPointUse.HOME)
					.setValue(r.email());
		}
	}

	/**
	 * @param member     the member's patient
	 * @param subscriber the subscriber's patient, or null when the subscriber is not in the feed
	 * @param insurer    the source's insurance company
	 */
	public static void applyCoverage(Coverage c, FeedRow r, String source, Reference member, Reference subscriber,
			Reference insurer) {
		tag(c, source);
		replaceIdentifier(c.getIdentifier(), coverageSystem(source), r.coverageKey(), null, null);
		c.getIdentifier().removeIf(i -> memberSystem(source).equals(i.getSystem()));
		replaceIdentifier(c.getIdentifier(), MEMBER_ID_SYSTEM, r.memberId(), "MB", "Member Number");
		c.setStatus(r.active() ? Coverage.CoverageStatus.ACTIVE : Coverage.CoverageStatus.CANCELLED);
		if (r.coverageType() != null) {
			c.setType(code(CS_LOCAL, r.coverageType(), capitalize(r.coverageType()) + " coverage"));
		}
		c.setBeneficiary(member.copy());
		c.setSubscriberId(r.subscriberId());
		if (subscriber != null) {
			c.setSubscriber(subscriber.copy());
			c.setPolicyHolder(subscriber.copy());
		} else {
			c.setSubscriber(null);
			c.setPolicyHolder(null);
		}
		c.setDependent(r.dependentSequence());
		c.setRelationship(code(CS_SUBSCRIBER_RELATIONSHIP, r.relationship(), capitalize(r.relationship())));
		Period period = new Period().setStartElement(new DateTimeType(r.coverageStart().toString()));
		if (r.coverageEnd() != null) {
			period.setEndElement(new DateTimeType(r.coverageEnd().toString()));
		}
		c.setPeriod(period);
		c.getPayor().clear();
		c.addPayor(insurer.copy());
		c.getClass_().removeIf(k -> isClass(k, "group") || isClass(k, "plan"));
		if (r.groupNumber() != null) {
			c.addClass_().setType(code(CS_COVERAGE_CLASS, "group", "Group")).setValue(r.groupNumber()).setName(r.groupName());
		}
		c.addClass_().setType(code(CS_COVERAGE_CLASS, "plan", "Plan")).setValue(r.planCode()).setName(r.planName());
		c.setNetwork(r.network());
		c.getCostToBeneficiary().removeIf(k -> FEED_COST_TYPES.contains(k.getType().getCodingFirstRep().getCode()));
		cost(c, "gpvisit", "Primary care visit copay", r.copayAmount());
		cost(c, "spvisit", "Specialist visit copay", r.specialistCopayAmount());
		cost(c, "emergency", "Emergency copay", r.emergencyCopayAmount());
		cost(c, "deductible", "Deductible", r.deductibleAmount());
	}

	/** A member who left the feed: the coverage is cancelled and ends on {@code today}. */
	public static boolean end(Coverage c, LocalDate today) {
		if (c.getStatus() != Coverage.CoverageStatus.ACTIVE) {
			return false;
		}
		c.setStatus(Coverage.CoverageStatus.CANCELLED);
		Period period = c.getPeriod();
		LocalDate end = period.getEnd() == null ? null
				: period.getEnd().toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
		if (end == null || end.isAfter(today)) {
			period.setEndElement(new DateTimeType(today.toString()));
		}
		return true;
	}

	/** Same content, ignoring server-managed metadata (version, last updated). */
	public static boolean sameContent(FhirContext ctx, Resource a, Resource b) {
		return encode(ctx, a).equals(encode(ctx, b));
	}

	private static String encode(FhirContext ctx, Resource r) {
		Resource copy = r.copy();
		copy.getMeta().setVersionId(null).setLastUpdated(null).setSource(null);
		copy.setIdElement(null);
		copy.getMeta().getTag().sort((x, y) -> (x.getSystem() + x.getCode()).compareTo(y.getSystem() + y.getCode()));
		return ctx.newJsonParser().encodeResourceToString(copy);
	}

	private static void tag(Resource r, String source) {
		boolean has = r.getMeta().getTag().stream().anyMatch(t -> TAG_SYSTEM.equals(t.getSystem()) && source.equals(t.getCode()));
		if (!has) {
			r.getMeta().addTag(new Coding(TAG_SYSTEM, source, "Eligibility feed " + source));
		}
	}

	private static void replaceIdentifier(List<Identifier> ids, String system, String value, String typeCode, String typeText) {
		ids.removeIf(i -> system.equals(i.getSystem()));
		Identifier id = new Identifier().setSystem(system).setValue(value);
		if (typeCode != null) {
			id.setType(new CodeableConcept(new Coding(CS_IDENTIFIER_TYPE, typeCode, typeText)).setText(typeText));
		}
		ids.add(0, id);
	}

	private static boolean isClass(Coverage.ClassComponent k, String type) {
		return k.getType().getCoding().stream().anyMatch(cd -> CS_COVERAGE_CLASS.equals(cd.getSystem()) && type.equals(cd.getCode()));
	}

	private static void cost(Coverage c, String type, String display, BigDecimal amount) {
		if (amount != null) {
			c.addCostToBeneficiary().setType(code(CS_COPAY_TYPE, type, display)).setValue(usd(amount));
		}
	}

	private static String capitalize(String s) {
		return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
	}
}
