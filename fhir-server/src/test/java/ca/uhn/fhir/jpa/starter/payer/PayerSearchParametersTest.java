// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.SearchParameter;
import org.hl7.fhir.r4.model.StringType;
import org.junit.jupiter.api.Test;

import ca.uhn.fhir.context.FhirContext;

class PayerSearchParametersTest {

	@Test
	void subscriberIdSearchParameterPointsAtTheMemberId() {
		SearchParameter sp = PayerSearchParameters.definitions().get(0);
		assertEquals("subscriber-id", sp.getCode());
		assertEquals("Coverage", sp.getBase().get(0).getCode());
		assertEquals(Enumerations.SearchParamType.TOKEN, sp.getType());
		assertEquals(Enumerations.PublicationStatus.ACTIVE, sp.getStatus());

		Coverage coverage = new Coverage();
		coverage.setSubscriberId("MBR-555");
		List<StringType> values = FhirContext.forR4Cached().newFhirPath().evaluate(coverage, sp.getExpression(), StringType.class);
		assertEquals(List.of("MBR-555"), values.stream().map(StringType::getValue).toList());
	}
}
