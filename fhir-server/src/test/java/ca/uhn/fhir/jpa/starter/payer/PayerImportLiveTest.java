// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;

import org.hl7.fhir.r4.model.Bundle;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Maps every row of a real payer database and validates each resource against FHIR R4.
 * Runs only when PAYER_TEST_DB_URL (plus PAYER_TEST_DB_USERNAME / PAYER_TEST_DB_PASSWORD) is set.
 */
class PayerImportLiveTest {

	@Test
	void everyRowBecomesValidFhir() throws Exception {
		String url = System.getenv("PAYER_TEST_DB_URL");
		Assumptions.assumeTrue(url != null && !url.isBlank(), "PAYER_TEST_DB_URL not set");
		Bundle bundle;
		try (Connection conn = DriverManager.getConnection(url, System.getenv("PAYER_TEST_DB_USERNAME"),
				System.getenv("PAYER_TEST_DB_PASSWORD"))) {
			bundle = new PayerImportService(new PayerSourceProperties(), null, null).buildTransaction(conn);
		}
		assertFalse(bundle.getEntry().isEmpty());
		List<String> problems = new ArrayList<>();
		for (Bundle.BundleEntryComponent e : bundle.getEntry()) {
			for (String err : FhirR4Validation.errors(e.getResource())) {
				problems.add(e.getRequest().getUrl() + " -> " + err);
			}
		}
		System.out.println("Validated " + bundle.getEntry().size() + " resources from the payer database");
		assertTrue(problems.isEmpty(), problems.size() + " validation error(s):\n" + String.join("\n", problems));
	}
}
