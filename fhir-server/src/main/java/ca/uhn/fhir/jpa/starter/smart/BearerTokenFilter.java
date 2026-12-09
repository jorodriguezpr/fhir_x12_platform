// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.io.IOException;

import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.InvalidTokenException;
import ca.uhn.fhir.jpa.starter.smart.SmartTokenValidator.SmartPrincipal;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Protects the non-FHIR endpoints that also give access to data (MCP at /mcp/*, CDS Hooks at
 * /cds-services/*): a valid token with the admin role or a {@code system/} or {@code user/} scope is required.
 */
public class BearerTokenFilter implements Filter {

	private final SmartTokenValidator validator;

	public BearerTokenFilter(SmartTokenValidator validator) {
		this.validator = validator;
	}

	@Override
	public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		HttpServletRequest req = (HttpServletRequest) request;
		HttpServletResponse res = (HttpServletResponse) response;
		if ("OPTIONS".equals(req.getMethod())) {
			chain.doFilter(request, response);
			return;
		}
		String header = req.getHeader("Authorization");
		if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
			try {
				SmartPrincipal p = validator.validate(header.substring(7).trim());
				boolean allowed = p.admin()
						|| p.scopes().stream().anyMatch(s -> s.context() != SmartScope.Context.PATIENT);
				if (allowed) {
					chain.doFilter(request, response);
					return;
				}
				res.sendError(HttpServletResponse.SC_FORBIDDEN, "The token's scopes do not allow this endpoint");
				return;
			} catch (InvalidTokenException e) {
				// fall through to 401
			}
		}
		res.setHeader("WWW-Authenticate", "Bearer realm=\"fhir\"");
		res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "A valid bearer access token is required");
	}
}
