// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import org.hl7.fhir.r4.model.Bundle;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import ca.uhn.fhir.jpa.api.dao.IFhirSystemDao;
import ca.uhn.fhir.jpa.starter.annotations.OnR4Condition;

/** Payer operations ($submit for claims and eligibility, $import-payer-data). FHIR R4 only. */
@Configuration
@Conditional(OnR4Condition.class)
@EnableConfigurationProperties(PayerSourceProperties.class)
public class PayerConfig {

	@Bean
	@SuppressWarnings("unchecked")
	public PayerImportService payerImportService(PayerSourceProperties source, DaoRegistry daoRegistry,
			IFhirSystemDao<?, ?> systemDao) {
		return new PayerImportService(source, daoRegistry, (IFhirSystemDao<Bundle, ?>) systemDao);
	}

	@Bean
	public PayerSearchParameters payerSearchParameters(DaoRegistry daoRegistry,
			ca.uhn.fhir.rest.server.util.ISearchParamRegistry searchParamRegistry,
			ca.uhn.fhir.batch2.api.IJobCoordinator jobCoordinator) {
		return new PayerSearchParameters(daoRegistry, searchParamRegistry, jobCoordinator);
	}

	@Bean
	public PayerOperationsProvider payerOperationsProvider(DaoRegistry daoRegistry, PayerImportService importService) {
		return new PayerOperationsProvider(daoRegistry, importService);
	}
}
