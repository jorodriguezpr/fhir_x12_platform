// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.jpa.starter.payer.Row;
import org.hl7.fhir.r4.model.Enumerations.AdministrativeGender;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One row of an insurer's eligibility table: one member (subscriber or dependent) in one plan.
 * See docs/ELIGIBILITY-FEED.md for the table definition.
 */
public record FeedRow(
		int rowNumber,
		String memberId,
		String contractNo,
		String subscriberId,
		String relationship,
		String dependentSequence,
		String lastName,
		String firstName,
		String middleName,
		String nameSuffix,
		LocalDate birthDate,
		AdministrativeGender gender,
		String addressLine1,
		String addressLine2,
		String city,
		String state,
		String postalCode,
		String phone,
		String email,
		String groupNumber,
		String groupName,
		String planCode,
		String planName,
		String coverageType,
		String network,
		LocalDate coverageStart,
		LocalDate coverageEnd,
		boolean active,
		BigDecimal copayAmount,
		BigDecimal specialistCopayAmount,
		BigDecimal emergencyCopayAmount,
		BigDecimal deductibleAmount) {

	/** Columns every eligibility table must have. */
	public static final List<String> REQUIRED_COLUMNS =
			List.of("member_id", "last_name", "first_name", "birth_date", "plan_code", "coverage_start");

	/** All columns the sync reads; the optional ones may be left out of the table. */
	public static final List<String> COLUMNS = List.of("member_id", "contract_no", "subscriber_id", "relationship_code",
			"dependent_sequence", "last_name", "first_name", "middle_name", "name_suffix", "birth_date", "gender",
			"address_line1", "address_line2", "city", "state", "postal_code", "phone", "email", "group_number",
			"group_name", "plan_code", "plan_name", "coverage_type", "network", "coverage_start", "coverage_end", "status",
			"copay_amount", "specialist_copay_amount", "emergency_copay_amount", "deductible_amount");

	private static final Set<String> INACTIVE = Set.of("cancelled", "canceled", "terminated", "inactive", "ended", "c",
			"t", "i", "6");

	/** The coverage this row describes: one member in one plan. */
	public String coverageKey() {
		return memberId + ":" + planCode;
	}

	public boolean isSubscriber() {
		return "self".equals(relationship);
	}

	/** Result of reading one row: the row, or why it was rejected. */
	public record Parsed(FeedRow row, String memberId, String planCode, String error) {}

	public static Parsed parse(Row r, int rowNumber) {
		List<String> problems = new ArrayList<>();
		String memberId = r.str("member_id");
		String planCode = r.str("plan_code");
		String lastName = r.str("last_name");
		String firstName = r.str("first_name");
		if (memberId == null) {
			problems.add("member_id is empty");
		}
		if (planCode == null) {
			problems.add("plan_code is empty");
		}
		if (lastName == null) {
			problems.add("last_name is empty");
		}
		if (firstName == null) {
			problems.add("first_name is empty");
		}
		LocalDate birthDate = date(r, "birth_date", problems, true);
		LocalDate start = date(r, "coverage_start", problems, true);
		LocalDate end = date(r, "coverage_end", problems, false);
		if (start != null && end != null && end.isBefore(start)) {
			problems.add("coverage_end is before coverage_start");
		}
		if (birthDate != null && birthDate.isAfter(LocalDate.now())) {
			problems.add("birth_date is in the future");
		}
		String contractNo = r.str("contract_no");
		if (contractNo != null && !contractNo.matches("[A-Za-z0-9_.\\-]{1,64}")) {
			problems.add("contract_no '" + contractNo + "' may only hold letters, digits, - _ . (up to 64)");
		}
		String subscriberId = r.has("subscriber_id") ? r.str("subscriber_id") : memberId;
		String relationship = relationship(r.str("relationship_code"), memberId, subscriberId);
		if (relationship == null) {
			problems.add("relationship_code '" + r.str("relationship_code") + "' is not known");
		}
		AdministrativeGender gender = gender(r.str("gender"));
		if (gender == null) {
			problems.add("gender '" + r.str("gender") + "' is not known");
		}
		String status = r.str("status");
		boolean active = status == null || !INACTIVE.contains(status.toLowerCase(Locale.ROOT));
		BigDecimal copay = amount(r, "copay_amount", problems);
		BigDecimal specialist = amount(r, "specialist_copay_amount", problems);
		BigDecimal emergency = amount(r, "emergency_copay_amount", problems);
		BigDecimal deductible = amount(r, "deductible_amount", problems);
		if (!problems.isEmpty()) {
			return new Parsed(null, memberId, planCode, String.join("; ", problems));
		}
		FeedRow row = new FeedRow(rowNumber, memberId, contractNo, subscriberId, relationship, r.str("dependent_sequence"), lastName,
				firstName, r.str("middle_name"), r.str("name_suffix"), birthDate, gender, r.str("address_line1"),
				r.str("address_line2"), r.str("city"), upper(r.str("state")), r.str("postal_code"), r.str("phone"),
				r.str("email"), r.str("group_number"), r.str("group_name"), planCode, r.str("plan_name"),
				lower(r.str("coverage_type")), r.str("network"), start, end, active, copay, specialist, emergency,
				deductible);
		return new Parsed(row, memberId, planCode, null);
	}

	/**
	 * FHIR subscriber-relationship code from an X12 individual relationship code (18 self, 01 spouse, 19 child,
	 * 53 life partner, 32/33 parent) or a word; blank means self when the member is the subscriber.
	 */
	static String relationship(String code, String memberId, String subscriberId) {
		if (code == null) {
			return memberId != null && memberId.equals(subscriberId) ? "self" : "other";
		}
		return switch (code.trim().toLowerCase(Locale.ROOT)) {
			case "18", "self", "subscriber", "s", "e", "employee" -> "self";
			case "01", "1", "spouse", "sp" -> "spouse";
			case "19", "child", "ch", "c", "dependent" -> "child";
			case "53", "domestic partner", "life partner", "partner", "common" -> "common";
			case "32", "33", "parent", "mother", "father" -> "parent";
			case "g8", "other", "o", "21", "unknown" -> "other";
			default -> null;
		};
	}

	static AdministrativeGender gender(String code) {
		if (code == null) {
			return AdministrativeGender.UNKNOWN;
		}
		return switch (code.trim().toLowerCase(Locale.ROOT)) {
			case "m", "male" -> AdministrativeGender.MALE;
			case "f", "female" -> AdministrativeGender.FEMALE;
			case "o", "x", "other" -> AdministrativeGender.OTHER;
			case "u", "unknown" -> AdministrativeGender.UNKNOWN;
			default -> null;
		};
	}

	private static LocalDate date(Row r, String column, List<String> problems, boolean required) {
		java.util.Date d = r.date(column);
		if (d != null) {
			return d instanceof java.sql.Date sd ? sd.toLocalDate()
					: d.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
		}
		String s = r.str(column);
		if (s == null) {
			if (required) {
				problems.add(column + " is empty");
			}
			return null;
		}
		for (DateTimeFormatter f : List.of(DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.BASIC_ISO_DATE)) {
			try {
				return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s, f);
			} catch (DateTimeParseException e) {
				// try the next format
			}
		}
		problems.add(column + " '" + s + "' is not a date (use yyyy-mm-dd)");
		return null;
	}

	private static BigDecimal amount(Row r, String column, List<String> problems) {
		if (!r.has(column)) {
			return null;
		}
		BigDecimal d = r.dec(column);
		if (d == null || d.signum() < 0) {
			problems.add(column + " '" + r.str(column) + "' is not an amount");
			return null;
		}
		return d;
	}

	private static String upper(String s) {
		return s == null ? null : s.toUpperCase(Locale.ROOT);
	}

	private static String lower(String s) {
		return s == null ? null : s.toLowerCase(Locale.ROOT);
	}
}
