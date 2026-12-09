// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.smart;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.hl7.fhir.instance.model.api.IBaseConformance;
import org.hl7.fhir.r4.model.CapabilityStatement;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.UriType;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ca.uhn.fhir.interceptor.api.Hook;
import ca.uhn.fhir.interceptor.api.Interceptor;
import ca.uhn.fhir.interceptor.api.Pointcut;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Tells clients where to get tokens, the two standard ways:
 * {@code GET [base]/.well-known/smart-configuration} (SMART App Launch 2.x) and the
 * {@code oauth-uris} extension in the CapabilityStatement's {@code rest.security}.
 */
@Interceptor
public class SmartDiscovery implements Filter {

	static final List<String> SCOPES = List.of("openid", "fhirUser", "launch", "launch/patient", "offline_access",
			"patient/*.read", "patient/*.rs", "user/*.read", "user/*.write", "user/*.cruds", "system/*.read",
			"system/*.write", "system/*.cruds");

	private final SmartProperties props;
	private final byte[] document;

	public SmartDiscovery(SmartProperties props) {
		this.props = props;
		ObjectMapper json = new ObjectMapper();
		ObjectNode doc = json.createObjectNode();
		doc.put("issuer", props.getIssuer());
		doc.put("jwks_uri", props.getJwksUri());
		doc.put("authorization_endpoint", props.getAuthorizationEndpoint());
		doc.put("token_endpoint", props.getTokenEndpoint());
		array(doc, "grant_types_supported", "authorization_code", "client_credentials", "refresh_token");
		array(doc, "token_endpoint_auth_methods_supported", "client_secret_basic", "client_secret_post", "private_key_jwt");
		array(doc, "code_challenge_methods_supported", "S256");
		ArrayNode scopes = doc.putArray("scopes_supported");
		SCOPES.forEach(scopes::add);
		array(doc, "response_types_supported", "code");
		array(doc, "capabilities", "launch-standalone", "client-public", "client-confidential-symmetric",
				"client-confidential-asymmetric", "context-standalone-patient", "permission-patient", "permission-user",
				"permission-v1", "permission-v2", "sso-openid-connect");
		document = doc.toString().getBytes(StandardCharsets.UTF_8);
	}

	private static void array(ObjectNode doc, String name, String... values) {
		ArrayNode a = doc.putArray(name);
		for (String v : values) {
			a.add(v);
		}
	}

	/** Serves /fhir/.well-known/smart-configuration (registered for that path only). */
	@Override
	public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		HttpServletRequest req = (HttpServletRequest) request;
		HttpServletResponse res = (HttpServletResponse) response;
		if (!"GET".equals(req.getMethod())) {
			res.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
			return;
		}
		res.setStatus(200);
		res.setContentType("application/json");
		res.setCharacterEncoding("UTF-8");
		res.setHeader("Access-Control-Allow-Origin", "*");
		res.getOutputStream().write(document);
	}

	/** Adds the SMART security section to every CapabilityStatement the server returns. */
	@Hook(Pointcut.SERVER_CAPABILITY_STATEMENT_GENERATED)
	public void addSecurity(IBaseConformance capabilityStatement) {
		if (!(capabilityStatement instanceof CapabilityStatement cs)) {
			return;
		}
		for (CapabilityStatement.CapabilityStatementRestComponent rest : cs.getRest()) {
			CapabilityStatement.CapabilityStatementRestSecurityComponent security = rest.getSecurity();
			security.setCors(true);
			security.getService().clear();
			security.addService(new CodeableConcept().addCoding(new Coding(
					"http://terminology.hl7.org/CodeSystem/restful-security-service", "SMART-on-FHIR", "SMART-on-FHIR")));
			security.setDescription("OAuth2 bearer tokens (SMART on FHIR). See .well-known/smart-configuration.");
			security.getExtension().removeIf(e -> e.getUrl().endsWith("oauth-uris"));
			Extension oauth = new Extension("http://fhir-registry.smarthealthit.org/StructureDefinition/oauth-uris");
			oauth.addExtension("authorize", new UriType(props.getAuthorizationEndpoint()));
			oauth.addExtension("token", new UriType(props.getTokenEndpoint()));
			security.addExtension(oauth);
		}
	}
}
