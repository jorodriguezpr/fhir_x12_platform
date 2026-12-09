// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.payer;

import java.util.List;

import org.hl7.fhir.common.hapi.validation.support.CommonCodeSystemsTerminologyService;
import org.hl7.fhir.common.hapi.validation.support.InMemoryTerminologyServerValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.SnapshotGeneratingValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.hl7.fhir.instance.model.api.IBaseResource;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.DefaultProfileValidationSupport;
import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.ResultSeverityEnum;
import ca.uhn.fhir.validation.SingleValidationMessage;

/** Validates resources against the FHIR R4 base specification, offline. Shared by the tests. */
public final class FhirR4Validation {

	static final FhirContext CTX = FhirContext.forR4Cached();
	private static FhirValidator validator;

	private FhirR4Validation() {}

	static synchronized FhirValidator validator() {
		if (validator == null) {
			ValidationSupportChain chain = new ValidationSupportChain(
					new DefaultProfileValidationSupport(CTX),
					new SnapshotGeneratingValidationSupport(CTX),
					new InMemoryTerminologyServerValidationSupport(CTX),
					new CommonCodeSystemsTerminologyService(CTX));
			FhirInstanceValidator module = new FhirInstanceValidator(chain);
			module.setAnyExtensionsAllowed(true);
			validator = CTX.newValidator().registerValidatorModule(module);
		}
		return validator;
	}

	/** Error and fatal messages, as "location: message". Empty when the resource is valid. */
	public static List<String> errors(IBaseResource resource) {
		return validator().validateWithResult(resource).getMessages().stream()
				.filter(m -> m.getSeverity() == ResultSeverityEnum.ERROR || m.getSeverity() == ResultSeverityEnum.FATAL)
				.filter(FhirR4Validation::notAboutConditionalReferences)
				.map(m -> m.getLocationString() + ": " + m.getMessage())
				.toList();
	}

	/** Conditional references (Patient?identifier=...) are only valid inside a transaction; the import uses one. */
	private static boolean notAboutConditionalReferences(SingleValidationMessage m) {
		String msg = m.getMessage() == null ? "" : m.getMessage();
		return !(msg.contains("?identifier=") || msg.contains("urn:payerdb:"));
	}
}
