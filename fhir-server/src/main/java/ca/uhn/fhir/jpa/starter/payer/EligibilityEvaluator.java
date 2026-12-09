// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.CoverageEligibilityRequest;
import org.hl7.fhir.r4.model.CoverageEligibilityResponse;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.InsurancePlan;
import org.hl7.fhir.r4.model.Money;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.UnsignedIntType;

/**
 * Answers a CoverageEligibilityRequest from the coverages on file: for each coverage, whether it is
 * in force on the date of service, the benefit period, and the patient's costs.
 *
 * <p>When the coverage names an {@link InsurancePlan} (see {@link BenefitLookup}), the answer is per
 * requested benefit category (X12 service type): category 30 (health benefit plan coverage) gets the costs
 * plus one item per other benefit type of the plan; any other category is answered as covered when the plan
 * lists it and as excluded ({@code excluded = true}) when it does not. A benefit's {@code limit.code} becomes
 * the item's {@code term} (e.g. an X12 time period qualifier). The deductible already used is reported as the
 * deductible benefit's {@code usedMoney}.
 */
public final class EligibilityEvaluator {

	private EligibilityEvaluator() {}

	/**
	 * @param request    the request, already stored (its id is used for {@code response.request})
	 * @param coverages  the coverages to check: those named in the request, or the patient's coverages with this insurer
	 * @param now        creation time of the response
	 */
	public static CoverageEligibilityResponse evaluate(CoverageEligibilityRequest request, List<Coverage> coverages, Date now) {
		return evaluate(request, coverages, BenefitLookup.Benefits.NONE, now);
	}

	public static CoverageEligibilityResponse evaluate(CoverageEligibilityRequest request, List<Coverage> coverages,
			BenefitLookup.Benefits benefits, Date now) {
		CoverageEligibilityResponse r = new CoverageEligibilityResponse();
		r.setStatus(CoverageEligibilityResponse.EligibilityResponseStatus.ACTIVE);
		for (var p : request.getPurpose()) {
			r.addPurpose(CoverageEligibilityResponse.EligibilityResponsePurpose.fromCode(p.getValue().toCode()));
		}
		if (r.getPurpose().isEmpty()) {
			r.addPurpose(CoverageEligibilityResponse.EligibilityResponsePurpose.VALIDATION);
		}
		r.setPatient(request.getPatient().copy());
		if (request.hasServiced()) {
			r.setServiced(request.getServiced().copy());
		}
		r.setCreated(now);
		if (request.hasProvider()) {
			r.setRequestor(request.getProvider().copy());
		}
		r.setRequest(new Reference(request.getIdElement().toUnqualifiedVersionless()));
		r.setInsurer(request.getInsurer().copy());

		Date serviceDate = serviceDate(request, now);
		String patientId = CoverageRules.idPart(request.getPatient());
		String insurerId = CoverageRules.idPart(request.getInsurer());

		if (coverages.isEmpty()) {
			r.setOutcome(Enumerations.RemittanceOutcome.COMPLETE);
			r.setDisposition("No coverage found for this patient with this insurer.");
			r.addError().setCode(code(CS_LOCAL, "no-coverage", "No coverage on file"));
			return r;
		}

		int inForce = 0;
		List<String> reasons = new ArrayList<>();
		for (Coverage c : coverages) {
			List<CoverageRules.Problem> problems = CoverageRules.check(c, patientId, insurerId, serviceDate);
			CoverageEligibilityResponse.InsuranceComponent ins = r.addInsurance()
					.setCoverage(new Reference(c.getIdElement().toUnqualifiedVersionless()))
					.setInforce(problems.isEmpty());
			if (c.hasPeriod()) {
				ins.setBenefitPeriod(c.getPeriod().copy());
			}
			if (problems.isEmpty()) {
				inForce++;
				String key = c.getIdElement().toUnqualifiedVersionless().getValue();
				InsurancePlan plan = benefits.plans().get(key);
				if (plan == null) {
					ins.addItem(benefits(c, request, benefits.deductibleUsed().get(key)));
				} else {
					for (CoverageEligibilityResponse.ItemsComponent item : planItems(c, request, plan, benefits.deductibleUsed().get(key))) {
						ins.addItem(item);
					}
				}
			} else {
				for (CoverageRules.Problem p : problems) {
					reasons.add(p.text());
				}
			}
		}
		r.setOutcome(Enumerations.RemittanceOutcome.COMPLETE);
		if (inForce > 0) {
			r.setDisposition("Eligible: " + inForce + " of " + coverages.size() + " coverage(s) in force on the service date.");
		} else {
			r.setDisposition("Not eligible: " + String.join("; ", reasons.stream().distinct().toList()) + ".");
			r.addError().setCode(code(CS_LOCAL, "not-in-force", "No coverage in force on the service date"));
		}
		return r;
	}

	static Date serviceDate(CoverageEligibilityRequest request, Date now) {
		if (request.hasServicedDateType()) {
			return request.getServicedDateType().getValue();
		}
		if (request.hasServicedPeriod() && request.getServicedPeriod().hasStart()) {
			return request.getServicedPeriod().getStart();
		}
		return now;
	}

	/** The patient's costs under this coverage, as one benefit item (category: health benefit plan coverage). */
	private static CoverageEligibilityResponse.ItemsComponent benefits(Coverage c, CoverageEligibilityRequest request,
			BigDecimal deductibleUsed) {
		CodeableConcept category = request.getItem().isEmpty() || !request.getItemFirstRep().hasCategory()
				? code(CS_X12_SERVICE_TYPE, "30", "Health Benefit Plan Coverage")
				: request.getItemFirstRep().getCategory().copy();
		return costs(c, category, deductibleUsed);
	}

	/** One item for the category with the coverage's costs (copay, copay %, deductible with what is used of it). */
	private static CoverageEligibilityResponse.ItemsComponent costs(Coverage c, CodeableConcept category, BigDecimal deductibleUsed) {
		CoverageEligibilityResponse.ItemsComponent item = new CoverageEligibilityResponse.ItemsComponent();
		item.setCategory(category);
		item.setExcluded(false);
		item.setUnit(code(CS_UNIT_TYPE, "individual", "Individual"));
		if (c.hasNetwork()) {
			item.setDescription("Network: " + c.getNetwork());
		}
		for (Coverage.CostToBeneficiaryComponent cost : c.getCostToBeneficiary()) {
			String type = cost.getType().getCodingFirstRep().getCode();
			if (cost.getValue() instanceof Money m) {
				String benefitCode = "deductible".equals(type) ? "deductible" : "copay";
				CoverageEligibilityResponse.BenefitComponent b = item.addBenefit()
						.setType(code(CS_BENEFIT_TYPE, benefitCode, null)).setAllowed(m.copy());
				if ("deductible".equals(benefitCode) && deductibleUsed != null) {
					b.setUsed(new Money().setValue(deductibleUsed).setCurrency(m.hasCurrency() ? m.getCurrency() : "USD"));
				}
			} else if (cost.getValue() instanceof Quantity q && q.hasValue()) {
				item.addBenefit().setType(code(CS_BENEFIT_TYPE, "copay-percent", null))
						.setAllowed(new UnsignedIntType(q.getValue().intValue()));
			}
		}
		return item;
	}

	/** Items per requested category when the coverage has an InsurancePlan (see the class comment). */
	private static List<CoverageEligibilityResponse.ItemsComponent> planItems(Coverage c, CoverageEligibilityRequest request,
			InsurancePlan plan, BigDecimal deductibleUsed) {
		Map<String, CodeableConcept> planTypes = new LinkedHashMap<>();
		for (InsurancePlan.InsurancePlanCoverageComponent cov : plan.getCoverage()) {
			for (InsurancePlan.CoverageBenefitComponent b : cov.getBenefit()) {
				b.getType().getCoding().stream().filter(cd -> CS_X12_SERVICE_TYPE.equals(cd.getSystem())).findFirst()
						.ifPresent(cd -> planTypes.put(cd.getCode(),
								b.getLimit().isEmpty() || !b.getLimitFirstRep().hasCode() ? null : b.getLimitFirstRep().getCode()));
			}
		}
		List<String> requested = new ArrayList<>();
		for (CoverageEligibilityRequest.DetailsComponent d : request.getItem()) {
			d.getCategory().getCoding().stream().filter(cd -> CS_X12_SERVICE_TYPE.equals(cd.getSystem()))
					.map(cd -> cd.getCode()).filter(code -> !requested.contains(code)).forEach(requested::add);
		}
		if (requested.isEmpty()) {
			requested.add("30");
		}
		List<CoverageEligibilityResponse.ItemsComponent> items = new ArrayList<>();
		for (String code : requested) {
			if ("30".equals(code)) {
				items.add(costs(c, code(CS_X12_SERVICE_TYPE, "30", "Health Benefit Plan Coverage"), deductibleUsed));
				for (Map.Entry<String, CodeableConcept> t : planTypes.entrySet()) {
					if (!"30".equals(t.getKey()) && !requested.contains(t.getKey())) {
						items.add(planItem(t.getKey(), t.getValue()));
					}
				}
			} else if (planTypes.containsKey(code)) {
				items.add(planItem(code, planTypes.get(code)));
			} else {
				CoverageEligibilityResponse.ItemsComponent excluded = new CoverageEligibilityResponse.ItemsComponent();
				excluded.setCategory(code(CS_X12_SERVICE_TYPE, code, null));
				excluded.setExcluded(true);
				excluded.setDescription("Not covered by the plan");
				items.add(excluded);
			}
		}
		return items;
	}

	private static CoverageEligibilityResponse.ItemsComponent planItem(String code, CodeableConcept term) {
		CoverageEligibilityResponse.ItemsComponent item = new CoverageEligibilityResponse.ItemsComponent();
		item.setCategory(code(CS_X12_SERVICE_TYPE, code, null));
		item.setExcluded(false);
		item.setUnit(code(CS_UNIT_TYPE, "individual", "Individual"));
		if (term != null) {
			item.setTerm(term.copy());
		}
		return item;
	}
}
