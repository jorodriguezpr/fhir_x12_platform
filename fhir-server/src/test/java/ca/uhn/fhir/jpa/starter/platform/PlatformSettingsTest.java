// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.logging.LogFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlatformSettingsTest {

	private static final ObjectMapper JSON = new ObjectMapper();

	@Test
	void decryptsWhatThePortalEncrypted() throws Exception {
		// The same vector is checked by the portal's PlatformStoreTest
		byte[] key = new byte[32];
		Arrays.fill(key, (byte) 1);
		PlatformSecrets secrets = new PlatformSecrets(key);
		JsonNode box = JSON.readTree("{\"v\":1,\"iv\":\"AgICAgICAgICAgIC\",\"data\":\"b7OlJSUOoGP1YCysgwLaQZdUx4+7\"}");
		assertEquals("hello", secrets.decrypt("test.secret", box));
		assertThrows(IllegalStateException.class, () -> secrets.decrypt("other.name", box));
	}

	@Test
	void mapsAddressesAndCors(@TempDir Path home) throws Exception {
		JsonNode s = JSON.readTree("""
				{"revision": 7, "realm": "fhir",
				 "addresses": {"keycloak": "https://auth.example.org:8543/", "fhirServer": "https://fhir.example.org:9443/fhir"},
				 "internal": {"keycloak": "http://localhost:8180", "fhirServer": "http://localhost:8080/fhir"},
				 "tls": {"enabled": false}, "cors": {"allowedOrigins": ["https://portal.example.org", "http://localhost:8000"]}}""");
		Map<String, Object> p = PlatformEnvironment.properties(s, home, LogFactory.getLog(getClass()));
		assertEquals("https://auth.example.org:8543/realms/fhir", p.get("smart.issuer"));
		assertEquals("http://localhost:8180/realms/fhir/protocol/openid-connect/certs", p.get("smart.jwks-fetch-uri"));
		assertFalse(p.containsKey("smart.jwks-uri"), "the published key address stays the public one");
		assertEquals("https://portal.example.org", p.get("hapi.fhir.cors.allowed_origin[0]"));
		assertEquals("http://localhost:8000", p.get("hapi.fhir.cors.allowed_origin[1]"));
		assertEquals("7", p.get("platform.settings-revision"));
		assertEquals("false", p.get("platform.tls-active"));
		assertFalse(p.containsKey("server.port"));
	}

	@Test
	void tlsNeedsAnInstalledCertificate(@TempDir Path home) throws Exception {
		JsonNode s = JSON.readTree("""
				{"addresses": {"fhirServer": "https://fhir.example.org:9443/fhir"},
				 "internal": {"fhirServer": "http://localhost:8080/fhir"}, "tls": {"enabled": true}}""");
		assertEquals("false", PlatformEnvironment.properties(s, home, LogFactory.getLog(getClass())).get("platform.tls-active"));

		Files.createDirectories(home.resolve("certs/current"));
		Files.writeString(home.resolve("certs/current/fullchain.pem"), "x");
		Files.writeString(home.resolve("certs/current/privkey.pem"), "x");
		Map<String, Object> p = PlatformEnvironment.properties(s, home, LogFactory.getLog(getClass()));
		assertEquals("true", p.get("platform.tls-active"));
		assertEquals("9443", p.get("server.port"));
		assertEquals("8080", p.get("platform.internal-port"));
		assertEquals("platform", p.get("server.ssl.bundle"));
		assertEquals("true", p.get("spring.ssl.bundle.pem.platform.reload-on-update"));
	}

	@Test
	void databaseConnectionsNeedTheirPassword(@TempDir Path home) throws Exception {
		JsonNode s = JSON.readTree("""
				{"connections": {"fhirDatabase": {"server": "sqlhost", "port": 1433, "database": "HL7FHIR", "encrypt": true,
				  "trustServerCertificate": false, "username": "fhir_app"},
				  "payerDatabase": {"server": "sqlhost", "database": "Elegibility", "username": "payer_reader"}}}""");
		Map<String, Object> without = PlatformEnvironment.properties(s, home, LogFactory.getLog(getClass()));
		assertFalse(without.containsKey("spring.datasource.url"), "no password: the configuration files stay in charge");

		byte[] key = new byte[32];
		Arrays.fill(key, (byte) 7);
		Files.writeString(home.resolve("platform.key"), java.util.Base64.getEncoder().encodeToString(key));
		Files.writeString(home.resolve("secrets.json"), "{\"values\":{\"db.fhir.password\":" + seal(key, "db.fhir.password", "Db-Pw1") + "}}");
		Map<String, Object> p = PlatformEnvironment.properties(s, home, LogFactory.getLog(getClass()));
		assertEquals("jdbc:sqlserver://sqlhost:1433;databaseName=HL7FHIR;encrypt=true;trustServerCertificate=false", p.get("spring.datasource.url"));
		assertEquals("fhir_app", p.get("spring.datasource.username"));
		assertEquals("Db-Pw1", p.get("spring.datasource.password"));
		assertFalse(p.containsKey("payer.source.url"), "the payer database has no password yet");
	}

	private static String seal(byte[] key, String name, String value) throws Exception {
		byte[] iv = new byte[12];
		new java.security.SecureRandom().nextBytes(iv);
		javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
		c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.GCMParameterSpec(128, iv));
		c.updateAAD(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		byte[] data = c.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		return "{\"v\":1,\"iv\":\"" + java.util.Base64.getEncoder().encodeToString(iv) + "\",\"data\":\""
				+ java.util.Base64.getEncoder().encodeToString(data) + "\"}";
	}

	@Test
	void ports() {
		assertEquals(443, PlatformEnvironment.port("https://fhir.example.org/fhir", 1));
		assertEquals(80, PlatformEnvironment.port("http://fhir.example.org", 1));
		assertEquals(9443, PlatformEnvironment.port("https://fhir.example.org:9443", 1));
	}
}
