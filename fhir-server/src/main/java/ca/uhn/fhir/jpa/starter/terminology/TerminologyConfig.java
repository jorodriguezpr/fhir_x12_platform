// Based on HAPI FHIR JPA Server Starter (Apache-2.0, Copyright Smile CDR, Inc. and the HAPI FHIR contributors).
// Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.terminology;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.ConceptValidationOptions;
import ca.uhn.fhir.context.support.IValidationSupport;
import ca.uhn.fhir.context.support.ValidationSupportContext;
import ca.uhn.fhir.jpa.starter.AppProperties;
import ca.uhn.fhir.jpa.starter.common.StarterJpaConfig;
import ca.uhn.fhir.jpa.starter.common.validation.OnRemoteTerminologyPresent;
import ca.uhn.fhir.rest.client.api.IClientInterceptor;
import ca.uhn.fhir.rest.client.api.IHttpRequest;
import ca.uhn.fhir.rest.client.api.IHttpResponse;
import org.hl7.fhir.common.hapi.validation.support.RemoteTerminologyServiceValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration
@Conditional(OnRemoteTerminologyPresent.class)
@Import(StarterJpaConfig.class)
public class TerminologyConfig {

	@Bean(name = "myHybridRemoteValidationSupportChain")
	public IValidationSupport addRemoteValidation(
			ValidationSupportChain theValidationSupport, FhirContext theFhirContext, AppProperties theAppProperties) {
		var values = theAppProperties.getRemoteTerminologyServicesMap().values();

		// If the remote terminology service is "*" and is the only one then forward all requests to the remote
		// terminology service
		if (values.size() == 1 && "*".equalsIgnoreCase(values.iterator().next().getSystem())) {
			var remoteSystem = values.iterator().next();
			theValidationSupport.addValidationSupport(
					0, preferJson(new RemoteTerminologyServiceValidationSupport(theFhirContext, remoteSystem.getUrl())));
			return theValidationSupport;

			// If there are multiple remote terminology services, then add each one to the validation chain
		} else {
			values.forEach((remoteSystem) -> theValidationSupport.addValidationSupport(
					0, preferJson(new RemoteTerminologyServiceValidationSupport(theFhirContext, remoteSystem.getUrl()) {
						@Override
						public boolean isCodeSystemSupported(
								ValidationSupportContext theValidationSupportContext, String theSystem) {
							return remoteSystem.getSystem().equalsIgnoreCase(theSystem);
						}

						@Override
						public CodeValidationResult validateCode(
								ValidationSupportContext theValidationSupportContext,
								ConceptValidationOptions theOptions,
								String theCodeSystem,
								String theCode,
								String theDisplay,
								String theValueSetUrl) {
							if (remoteSystem.getSystem().equalsIgnoreCase(theCodeSystem)) {
								return super.validateCode(
										theValidationSupportContext,
										theOptions,
										theCodeSystem,
										theCode,
										theDisplay,
										theValueSetUrl);
							}
							return null;
						}
					})));
		}
		return theValidationSupport;
	}

	/**
	 * Ask the remote terminology server for JSON. The HAPI client asks for XML first by default, and public
	 * servers such as tx.fhir.org now answer XML requests only for signed-in callers (HTTP 401), while the same
	 * request in JSON needs no login.
	 */
	static RemoteTerminologyServiceValidationSupport preferJson(RemoteTerminologyServiceValidationSupport theSupport) {
		theSupport.addClientInterceptor(new AcceptJsonInterceptor());
		return theSupport;
	}

	static class AcceptJsonInterceptor implements IClientInterceptor {
		static final String ACCEPT_JSON = "application/fhir+json;q=1.0, application/json+fhir;q=0.9";

		@Override
		public void interceptRequest(IHttpRequest theRequest) {
			theRequest.removeHeaders("Accept");
			theRequest.addHeader("Accept", ACCEPT_JSON);
		}

		@Override
		public void interceptResponse(IHttpResponse theResponse) {}
	}
}
