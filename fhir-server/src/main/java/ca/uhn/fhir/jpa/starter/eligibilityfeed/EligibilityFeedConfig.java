// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.eligibilityfeed;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirSystemDao;
import ca.uhn.fhir.jpa.starter.annotations.OnR4Condition;
import ca.uhn.fhir.jpa.starter.platform.PlatformFolder;
import org.hl7.fhir.r4.model.Bundle;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

/** Eligibility feeds: insurers' eligibility tables synchronised into the FHIR store. FHIR R4 only. */
@Configuration
@Conditional(OnR4Condition.class)
@EnableConfigurationProperties(EligibilityFeedProperties.class)
public class EligibilityFeedConfig {

	@Bean
	@SuppressWarnings("unchecked")
	public EligibilityFeedService eligibilityFeedService(EligibilityFeedProperties props, PlatformFolder folder,
			DaoRegistry daoRegistry, IFhirSystemDao<?, ?> systemDao) {
		return new EligibilityFeedService(props, new FeedSources(props, folder), daoRegistry, (IFhirSystemDao<Bundle, ?>) systemDao);
	}

	@Bean
	public EligibilityFeedScheduler eligibilityFeedScheduler(EligibilityFeedService service) {
		return new EligibilityFeedScheduler(service);
	}

	@Bean
	public EligibilityFeedProvider eligibilityFeedProvider(EligibilityFeedService service, EligibilityFeedScheduler scheduler) {
		return new EligibilityFeedProvider(service, scheduler);
	}
}
