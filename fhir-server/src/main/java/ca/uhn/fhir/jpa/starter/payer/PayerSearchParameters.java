// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.SearchParameter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import ca.uhn.fhir.batch2.api.IJobCoordinator;
import ca.uhn.fhir.batch2.jobs.reindex.ReindexJobParameters;
import ca.uhn.fhir.batch2.model.JobInstanceStartRequest;
import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirResourceDao;
import ca.uhn.fhir.rest.api.server.SystemRequestDetails;
import ca.uhn.fhir.rest.server.exceptions.ResourceGoneException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;
import ca.uhn.fhir.rest.server.util.ISearchParamRegistry;

/**
 * Search parameters the standard does not define but the payer needs. They are stored as ordinary
 * {@code SearchParameter} resources when the server starts, only when missing or changed. After a change the
 * existing resources of that type are re-indexed in the background (a batch job, about a minute or two), so
 * records stored before the parameter existed become searchable too.
 *
 * <ul>
 *   <li>{@code Coverage?subscriber-id=X}: the member ID on the insurance card ({@code Coverage.subscriberId}).</li>
 * </ul>
 */
public class PayerSearchParameters {

	private static final Logger ourLog = LoggerFactory.getLogger(PayerSearchParameters.class);

	private final DaoRegistry daoRegistry;
	private final ISearchParamRegistry searchParamRegistry;
	private final IJobCoordinator jobCoordinator;

	public PayerSearchParameters(DaoRegistry daoRegistry, ISearchParamRegistry searchParamRegistry,
			IJobCoordinator jobCoordinator) {
		this.daoRegistry = daoRegistry;
		this.searchParamRegistry = searchParamRegistry;
		this.jobCoordinator = jobCoordinator;
	}

	/** The search parameters this server adds. */
	public static List<SearchParameter> definitions() {
		SearchParameter subscriberId = new SearchParameter();
		subscriberId.setId("coverage-subscriber-id");
		subscriberId.setUrl("urn:fhir-portal:SearchParameter/coverage-subscriber-id");
		subscriberId.setName("subscriber-id");
		subscriberId.setStatus(Enumerations.PublicationStatus.ACTIVE);
		subscriberId.setDescription("Member ID on the insurance card (Coverage.subscriberId), exact match");
		subscriberId.setCode("subscriber-id");
		subscriberId.addBase("Coverage");
		subscriberId.setType(Enumerations.SearchParamType.TOKEN);
		subscriberId.setExpression("Coverage.subscriberId");
		return List.of(subscriberId);
	}

	@EventListener(ApplicationReadyEvent.class)
	public void ensure() {
		IFhirResourceDao<SearchParameter> dao = daoRegistry.getResourceDao(SearchParameter.class);
		SystemRequestDetails request = new SystemRequestDetails();
		Set<String> reindex = new LinkedHashSet<>();
		for (SearchParameter wanted : definitions()) {
			SearchParameter existing = null;
			try {
				existing = dao.read(wanted.getIdElement().toUnqualifiedVersionless(), request);
			} catch (ResourceNotFoundException | ResourceGoneException e) {
				// not there yet
			}
			if (existing != null
					&& wanted.getExpression().equals(existing.getExpression())
					&& wanted.getType() == existing.getType()
					&& existing.getStatus() == Enumerations.PublicationStatus.ACTIVE) {
				continue;
			}
			dao.update(wanted, request);
			wanted.getBase().forEach(base -> reindex.add(base.getCode()));
			ourLog.info("Search parameter {} {} on {}", wanted.getCode(), existing == null ? "added" : "updated",
					wanted.getBase().get(0).getCode());
		}
		if (!reindex.isEmpty()) {
			searchParamRegistry.forceRefresh();
			ReindexJobParameters parameters = new ReindexJobParameters();
			reindex.forEach(type -> parameters.addUrl(type + "?"));
			String jobId = jobCoordinator.startInstance(request, new JobInstanceStartRequest("REINDEX", parameters))
					.getInstanceId();
			ourLog.info("Re-indexing {} for the new search parameters (job {})", reindex, jobId);
		}
	}
}
