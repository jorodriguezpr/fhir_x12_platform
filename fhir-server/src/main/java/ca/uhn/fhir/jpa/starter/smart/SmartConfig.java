// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import org.slf4j.Logger;
import ca.uhn.fhir.jpa.api.dao.DaoRegistry;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * SMART on FHIR / OAuth2 protection. Active unless {@code smart.enabled=false}.
 * The interceptors are registered on the FHIR server in StarterJpaConfig.
 */
@Configuration
@EnableConfigurationProperties(SmartProperties.class)
@ConditionalOnProperty(prefix = "smart", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SmartConfig {

	private static final Logger ourLog = LoggerFactory.getLogger(SmartConfig.class);

	@Bean
	public SmartTokenValidator smartTokenValidator(SmartProperties props) {
		ourLog.info("SMART on FHIR enabled: tokens from issuer {} (keys {})", props.getIssuer(), props.getJwksFetchUri());
		return new SmartTokenValidator(props);
	}

	@Bean
	public InsurerMembership insurerMembership(DaoRegistry daoRegistry) {
		return new InsurerMembership(daoRegistry);
	}

	@Bean
	public SmartAuthorizationInterceptor smartAuthorizationInterceptor(SmartTokenValidator validator, InsurerMembership membership) {
		return new SmartAuthorizationInterceptor(validator, membership);
	}

	@Bean
	public SmartSearchNarrowingInterceptor smartSearchNarrowingInterceptor(SmartAuthorizationInterceptor auth) {
		return new SmartSearchNarrowingInterceptor(auth);
	}

	@Bean
	public SmartDiscovery smartDiscovery(SmartProperties props) {
		return new SmartDiscovery(props);
	}

	@Bean
	public FilterRegistrationBean<SmartDiscovery> smartConfigurationEndpoint(SmartDiscovery discovery) {
		FilterRegistrationBean<SmartDiscovery> bean = new FilterRegistrationBean<>(discovery);
		bean.addUrlPatterns("/fhir/.well-known/smart-configuration");
		bean.setOrder(0);
		return bean;
	}

	@Bean
	public FilterRegistrationBean<BearerTokenFilter> protectNonFhirEndpoints(SmartTokenValidator validator) {
		FilterRegistrationBean<BearerTokenFilter> bean = new FilterRegistrationBean<>(new BearerTokenFilter(validator));
		bean.addUrlPatterns("/mcp/*", "/cds-services/*");
		bean.setOrder(1);
		return bean;
	}
}
