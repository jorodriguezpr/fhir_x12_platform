// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.hl7.fhir.r4.model.Claim;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;

/**
 * A basic, transparent adjudication of a Claim against its focal Coverage:
 *
 * <ol>
 *   <li>The coverage must be in force for the patient, insurer and date of service (else outcome {@code error}).</li>
 *   <li>Each item: submitted = net (or unit price x quantity x factor).</li>
 *   <li>The patient pays the coverage's fixed copay once (on the first items) and then its copay percentage
 *       ({@code copaypct}) of the rest; the plan pays the remainder ({@code benefit}).</li>
 *   <li>A claim ({@code use = claim}) gets a payment of the benefit total; a pre-authorization gets a preAuthRef.</li>
 * </ol>
 * Deductibles, fee schedules and medical policy are not applied: plug real rules in here.
 */
public final class ClaimAdjudicator {

	private ClaimAdjudicator() {}

	/**
	 * @param claim    the claim, already stored (its id is used for {@code response.request})
	 * @param coverage the claim's focal coverage, or null when it could not be found
	 */
	public static ClaimResponse adjudicate(Claim claim, Coverage coverage, Date now) {
		ClaimResponse r = new ClaimResponse();
		r.setStatus(ClaimResponse.ClaimResponseStatus.ACTIVE);
		r.setType(claim.getType().copy());
		r.setUse(ClaimResponse.Use.fromCode(claim.getUse().toCode()));
		r.setPatient(claim.getPatient().copy());
		r.setCreated(now);
		r.setInsurer(claim.getInsurer().copy());
		r.setRequestor(claim.getProvider().copy());
		r.setRequest(new Reference(claim.getIdElement().toUnqualifiedVersionless()));

		Date serviceDate = claim.hasBillablePeriod() && claim.getBillablePeriod().hasStart()
				? claim.getBillablePeriod().getStart()
				: (claim.hasCreated() ? claim.getCreated() : now);
		if (coverage == null) {
			return error(r, "no-coverage", "The claim's coverage was not found.");
		}
		List<CoverageRules.Problem> problems = CoverageRules.check(coverage, CoverageRules.idPart(claim.getPatient()),
				CoverageRules.idPart(claim.getInsurer()), serviceDate);
		if (!problems.isEmpty()) {
			for (CoverageRules.Problem p : problems) {
				r.addError().setCode(code(CS_LOCAL, p.code(), p.text()));
			}
			r.setOutcome(ClaimResponse.RemittanceOutcome.ERROR);
			r.setDisposition("Rejected: " + String.join("; ", problems.stream().map(CoverageRules.Problem::text).toList()) + ".");
			return r;
		}
		if (claim.getItem().isEmpty()) {
			return error(r, "no-items", "The claim has no items to adjudicate.");
		}

		BigDecimal copayLeft = fixedCopay(coverage);
		BigDecimal percent = copayPercent(coverage);
		BigDecimal totalSubmitted = BigDecimal.ZERO;
		BigDecimal totalPatient = BigDecimal.ZERO;
		BigDecimal totalBenefit = BigDecimal.ZERO;
		for (Claim.ItemComponent item : claim.getItem()) {
			BigDecimal submitted = submitted(item);
			BigDecimal copay = copayLeft.min(submitted);
			copayLeft = copayLeft.subtract(copay);
			BigDecimal coinsurance = submitted.subtract(copay).multiply(percent)
					.divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
			BigDecimal patientShare = copay.add(coinsurance);
			BigDecimal benefit = submitted.subtract(patientShare);

			ClaimResponse.ItemComponent ri = r.addItem().setItemSequence(item.getSequence());
			ri.addAdjudication().setCategory(code(CS_ADJUDICATION, "submitted", "Submitted Amount")).setAmount(usd(submitted));
			ri.addAdjudication().setCategory(code(CS_ADJUDICATION, "eligible", "Eligible Amount")).setAmount(usd(submitted));
			if (copay.signum() > 0) {
				ri.addAdjudication().setCategory(code(CS_ADJUDICATION, "copay", "CoPay")).setAmount(usd(copay));
			}
			if (percent.signum() > 0) {
				ri.addAdjudication().setCategory(code(CS_ADJUDICATION, "eligpercent", "Eligible %"))
						.setValue(BigDecimal.valueOf(100).subtract(percent));
			}
			ri.addAdjudication().setCategory(code(CS_ADJUDICATION, "benefit", "Benefit Amount")).setAmount(usd(benefit));

			totalSubmitted = totalSubmitted.add(submitted);
			totalPatient = totalPatient.add(patientShare);
			totalBenefit = totalBenefit.add(benefit);
		}
		r.addTotal().setCategory(code(CS_ADJUDICATION, "submitted", "Submitted Amount")).setAmount(usd(totalSubmitted));
		if (totalPatient.signum() > 0) {
			r.addTotal().setCategory(code(CS_ADJUDICATION, "copay", "CoPay")).setAmount(usd(totalPatient));
		}
		r.addTotal().setCategory(code(CS_ADJUDICATION, "benefit", "Benefit Amount")).setAmount(usd(totalBenefit));
		r.setOutcome(ClaimResponse.RemittanceOutcome.COMPLETE);

		if (claim.hasTotal() && claim.getTotal().hasValue() && claim.getTotal().getValue().compareTo(totalSubmitted) != 0) {
			r.addProcessNote().setNumber(1).setType(Enumerations.NoteType.DISPLAY)
					.setText("Claim total " + claim.getTotal().getValue() + " differs from the sum of its items " + totalSubmitted + ".");
		}
		if (claim.getUse() == Claim.Use.CLAIM) {
			r.setDisposition("Claim settled: plan pays " + totalBenefit + " USD, patient pays " + totalPatient + " USD.");
			r.getPayment().setType(code(CS_PAYMENT_TYPE, "complete", "Complete"))
					.setDateElement(new DateType(now)).setAmount(usd(totalBenefit));
		} else {
			r.setDisposition("Pre-authorized: plan would pay " + totalBenefit + " USD, patient " + totalPatient + " USD.");
			r.setPreAuthRef("PA-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
			if (coverage.hasPeriod()) {
				r.setPreAuthPeriod(coverage.getPeriod().copy());
			}
		}
		return r;
	}

	private static ClaimResponse error(ClaimResponse r, String code, String text) {
		r.setOutcome(ClaimResponse.RemittanceOutcome.ERROR);
		r.setDisposition(text);
		r.addError().setCode(code(CS_LOCAL, code, text));
		return r;
	}

	static BigDecimal submitted(Claim.ItemComponent item) {
		if (item.hasNet() && item.getNet().hasValue()) {
			return item.getNet().getValue();
		}
		if (item.hasUnitPrice() && item.getUnitPrice().hasValue()) {
			BigDecimal q = item.hasQuantity() && item.getQuantity().hasValue() ? item.getQuantity().getValue() : BigDecimal.ONE;
			BigDecimal f = item.hasFactor() ? item.getFactor() : BigDecimal.ONE;
			return item.getUnitPrice().getValue().multiply(q).multiply(f).setScale(2, RoundingMode.HALF_UP);
		}
		return BigDecimal.ZERO;
	}

	private static BigDecimal fixedCopay(Coverage c) {
		BigDecimal sum = BigDecimal.ZERO;
		for (Coverage.CostToBeneficiaryComponent cost : c.getCostToBeneficiary()) {
			String type = cost.getType().getCodingFirstRep().getCode();
			if (cost.getValue() instanceof Money m && m.hasValue() && !"deductible".equals(type) && !"maxoutofpocket".equals(type)) {
				sum = sum.max(m.getValue()); // the largest fixed copay applies once per claim
			}
		}
		return sum;
	}

	private static BigDecimal copayPercent(Coverage c) {
		for (Coverage.CostToBeneficiaryComponent cost : c.getCostToBeneficiary()) {
			if (cost.getValue() instanceof Quantity q && q.hasValue() && !(cost.getValue() instanceof Money)) {
				return q.getValue().max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
			}
		}
		return BigDecimal.ZERO;
	}

}
