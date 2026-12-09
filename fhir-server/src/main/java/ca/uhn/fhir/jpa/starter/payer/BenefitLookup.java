// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static ca.uhn.fhir.jpa.starter.payer.PayerFhir.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.ClaimResponse;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.InsurancePlan;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.searchparam.SearchParameterMap;
import ca.uhn.fhir.rest.api.server.RequestDetails;
import ca.uhn.fhir.rest.param.ReferenceParam;
import ca.uhn.fhir.rest.param.TokenParam;

/**
 * What the eligibility evaluator needs beyond the coverage itself:
 * <ul>
 *   <li>the coverage's plan: {@code Coverage.class} of type {@code plan} names an {@link InsurancePlan} by
 *       identifier; the plan lists the covered benefit types (X12 service type codes);</li>
 *   <li>the deductible already used: the {@code deductible} adjudications of the patient's ClaimResponses
 *       from this insurer in the calendar year of the date of service.</li>
 * </ul>
 */
public final class BenefitLookup {

	/** Plans by coverage id ("Coverage/1" without version), deductible used by coverage id. */
	public record Benefits(Map<String, InsurancePlan> plans, Map<String, BigDecimal> deductibleUsed) {
		public static final Benefits NONE = new Benefits(Map.of(), Map.of());
	}

	private final DaoRegistry daoRegistry;

	public BenefitLookup(DaoRegistry daoRegistry) {
		this.daoRegistry = daoRegistry;
	}

	public Benefits lookup(List<Coverage> coverages, Date serviceDate, RequestDetails system) {
		Map<String, InsurancePlan> plans = new HashMap<>();
		Map<String, BigDecimal> used = new HashMap<>();
		for (Coverage c : coverages) {
			String key = c.getIdElement().toUnqualifiedVersionless().getValue();
			InsurancePlan plan = plan(c, system);
			if (plan != null) {
				plans.put(key, plan);
			}
			if (c.hasBeneficiary() && !c.getPayor().isEmpty()) {
				used.put(key, deductibleUsed(c, serviceDate, system));
			}
		}
		return new Benefits(plans, used);
	}

	private InsurancePlan plan(Coverage c, RequestDetails system) {
		for (Coverage.ClassComponent cls : c.getClass_()) {
			boolean isPlan = cls.getType().getCoding().stream()
					.anyMatch(cd -> CS_COVERAGE_CLASS.equals(cd.getSystem()) && "plan".equals(cd.getCode()));
			if (isPlan && cls.hasValue()) {
				SearchParameterMap map = SearchParameterMap.newSynchronous()
						.add(InsurancePlan.SP_IDENTIFIER, new TokenParam(cls.getValue()));
				List<IBaseResource> found = daoRegistry.getResourceDao(InsurancePlan.class).search(map, system).getResources(0, 1);
				if (!found.isEmpty()) {
					return (InsurancePlan) found.get(0);
				}
			}
		}
		return null;
	}

	private BigDecimal deductibleUsed(Coverage c, Date serviceDate, RequestDetails system) {
		int year = serviceDate.toInstant().atZone(ZoneId.systemDefault()).getYear();
		SearchParameterMap map = SearchParameterMap.newSynchronous()
				.add(ClaimResponse.SP_PATIENT, new ReferenceParam(c.getBeneficiary().getReferenceElement().toUnqualifiedVersionless().getValue()))
				.add(ClaimResponse.SP_INSURER, new ReferenceParam(c.getPayorFirstRep().getReferenceElement().toUnqualifiedVersionless().getValue()));
		BigDecimal total = BigDecimal.ZERO;
		for (IBaseResource r : daoRegistry.getResourceDao(ClaimResponse.class).search(map, system).getResources(0, 500)) {
			ClaimResponse cr = (ClaimResponse) r;
			if (!cr.hasCreated() || cr.getStatus() == ClaimResponse.ClaimResponseStatus.CANCELLED) {
				continue;
			}
			LocalDate created = cr.getCreated().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
			if (created.getYear() != year) {
				continue;
			}
			for (ClaimResponse.ItemComponent item : cr.getItem()) {
				total = total.add(deductible(item.getAdjudication()));
			}
			for (ClaimResponse.AddedItemComponent item : cr.getAddItem()) {
				total = total.add(deductible(item.getAdjudication()));
			}
		}
		return total;
	}

	private static BigDecimal deductible(List<ClaimResponse.AdjudicationComponent> adjudications) {
		BigDecimal sum = BigDecimal.ZERO;
		for (ClaimResponse.AdjudicationComponent a : adjudications) {
			for (Coding cd : a.getCategory().getCoding()) {
				if (CS_ADJUDICATION.equals(cd.getSystem()) && "deductible".equals(cd.getCode()) && a.hasAmount()) {
					sum = sum.add(a.getAmount().getValue());
				}
			}
		}
		return sum;
	}
}
