// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package ca.uhn.fhir.jpa.starter.platform;

import ca.uhn.fhir.jpa.starter.Application;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TLS from the platform folder: HTTPS on the public port with the installed certificate, plain HTTP on the
 * internal port for this machine, and a replaced certificate served without a restart.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, classes = {Application.class}, properties = {
		"spring.datasource.url=jdbc:h2:mem:dbplatformtls",
		"hapi.fhir.cr_enabled=false",
		"hapi.fhir.fhir_version=r4",
		"platform.home=" + PlatformTlsServerTest.HOME,
		"spring.ssl.bundle.watch.file.quiet-period=1s"
})
class PlatformTlsServerTest {

	static final String HOME = "target/platform-tls-test";
	private static int httpsPort;
	private static int internalPort;

	@BeforeAll
	static void platformFolder() throws IOException {
		Path home = Path.of(HOME);
		Files.createDirectories(home.resolve("certs/current"));
		copy("a", home);
		httpsPort = freePort();
		internalPort = freePort();
		String settings = """
				{"revision": 3, "realm": "fhir", "tls": {"enabled": true, "warnDays": 30},
				 "addresses": {"fhirServer": "https://localhost:%d/fhir", "keycloak": "https://localhost:8543"},
				 "internal": {"fhirServer": "http://localhost:%d/fhir", "keycloak": "http://localhost:8180"},
				 "cors": {"allowedOrigins": ["*"]}}""".formatted(httpsPort, internalPort);
		Files.writeString(home.resolve("settings.json"), settings);
	}

	private static void copy(String which, Path home) throws IOException {
		for (String f : new String[] {"privkey.pem", "fullchain.pem"}) {
			Path src = Path.of("src/test/resources/platform", which, f);
			Path tmp = home.resolve("certs/current/" + f + ".tmp");
			Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING);
			Files.move(tmp, home.resolve("certs/current/" + f), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static int freePort() throws IOException {
		try (ServerSocket s = new ServerSocket(0)) {
			return s.getLocalPort();
		}
	}

	private static String servedFingerprint() throws Exception {
		SSLContext ctx = SSLContext.getInstance("TLS");
		ctx.init(null, new TrustManager[] {new X509TrustManager() {
			public void checkClientTrusted(X509Certificate[] c, String a) {}

			public void checkServerTrusted(X509Certificate[] c, String a) {}

			public X509Certificate[] getAcceptedIssuers() {
				return new X509Certificate[0];
			}
		}}, null);
		HttpsURLConnection c = (HttpsURLConnection) URI.create("https://localhost:" + httpsPort + "/fhir/metadata").toURL().openConnection();
		c.setSSLSocketFactory(ctx.getSocketFactory());
		c.setHostnameVerifier((h, s) -> true);
		assertEquals(200, c.getResponseCode());
		byte[] der = c.getServerCertificates()[0].getEncoded();
		c.disconnect();
		return HexFormat.ofDelimiter(":").withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(der));
	}

	private static String fingerprintOf(String which) throws Exception {
		String pem = Files.readString(Path.of("src/test/resources/platform", which, "fullchain.pem"));
		String b64 = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
		byte[] der = java.util.Base64.getDecoder().decode(b64);
		return HexFormat.ofDelimiter(":").withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(der));
	}

	@Test
	void servesHttpsAndInternalHttpAndReloadsTheCertificate() throws Exception {
		assertEquals(fingerprintOf("a"), servedFingerprint());

		HttpURLConnection internal = (HttpURLConnection) URI.create("http://127.0.0.1:" + internalPort + "/fhir/metadata").toURL().openConnection();
		assertEquals(200, internal.getResponseCode());
		internal.disconnect();

		var status = new ObjectMapper().readTree(Path.of(HOME, "status/fhir-server.json").toFile());
		assertEquals(3, status.path("settingsRevision").asInt());
		assertTrue(status.path("tls").asBoolean());

		copy("b", Path.of(HOME));
		String expected = fingerprintOf("b");
		String served = null;
		for (int i = 0; i < 60 && !expected.equals(served); i++) {
			Thread.sleep(1000);
			served = servedFingerprint();
		}
		assertEquals(expected, served, "the replaced certificate is served without a restart");
	}
}
