// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.Reference;

/** Is a coverage in force for this patient, insurer and date? */
public final class CoverageRules {

	private CoverageRules() {}

	/** One reason why a coverage does not apply. {@code code} is from {@link PayerFhir#CS_LOCAL}. */
	public record Problem(String code, String text) {}

	/**
	 * @param patientId id part of the patient the service is for
	 * @param insurerId id part of the insurer asked, or null to accept any payor
	 * @param when      date of service
	 * @return empty when the coverage is in force
	 */
	public static List<Problem> check(Coverage coverage, String patientId, String insurerId, Date when) {
		List<Problem> problems = new ArrayList<>();
		if (coverage.getStatus() != Coverage.CoverageStatus.ACTIVE) {
			problems.add(new Problem("coverage-not-active",
					"Coverage status is " + (coverage.getStatus() == null ? "unknown" : coverage.getStatus().toCode())));
		}
		if (patientId != null && !patientId.equals(idPart(coverage.getBeneficiary()))) {
			problems.add(new Problem("beneficiary-mismatch", "The patient is not the beneficiary of this coverage"));
		}
		if (insurerId != null && coverage.getPayor().stream().noneMatch(p -> insurerId.equals(idPart(p)))) {
			problems.add(new Problem("payer-mismatch", "This coverage is not paid by the insurer named in the request"));
		}
		if (coverage.hasPeriod() && when != null) {
			Date start = coverage.getPeriod().getStart();
			Date end = coverage.getPeriod().getEnd();
			if (start != null && day(when).isBefore(day(start))) {
				problems.add(new Problem("before-coverage-period", "The service date is before the coverage starts"));
			}
			if (end != null && day(when).isAfter(day(end))) {
				problems.add(new Problem("after-coverage-period", "The service date is after the coverage ended"));
			}
		}
		return problems;
	}

	public static String idPart(Reference ref) {
		if (ref == null || !ref.hasReference()) {
			return null;
		}
		return ref.getReferenceElement().getIdPart();
	}

	/** Calendar date in the server's time zone (coverage periods are whole days). */
	private static LocalDate day(Date d) {
		return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
	}
}
