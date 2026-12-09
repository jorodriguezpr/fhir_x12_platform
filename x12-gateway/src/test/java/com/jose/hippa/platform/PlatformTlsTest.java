// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.apache.commons.logging.LogFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.fasterxml.jackson.databind.ObjectMapper;

/** The gateway with the platform certificate: served on the public port, replaced without a restart. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "spring.config.import=", "logging.file.name=", "platform.home=" + PlatformTlsTest.HOME,
        "spring.ssl.bundle.watch.file.quiet-period=1s"})
class PlatformTlsTest {

    static final String HOME = "target/platform-tls-test";
    private static int port;

    @BeforeAll
    static void platformFolder() throws IOException {
        Path home = Path.of(HOME);
        Files.createDirectories(home.resolve("certs/current"));
        copy("a");
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        Files.writeString(home.resolve("settings.json"), """
                {"revision": 5, "realm": "fhir", "tls": {"enabled": true},
                 "addresses": {"gateway": "https://localhost:%d/icgrtcore/services/Core"},
                 "internal": {"fhirServer": "http://localhost:8080/fhir", "keycloak": "http://localhost:8180"}}""".formatted(port));
    }

    private static void copy(String which) throws IOException {
        for (String f : new String[] {"privkey.pem", "fullchain.pem"}) {
            Path tmp = Path.of(HOME, "certs/current", f + ".tmp");
            Files.copy(Path.of("src/test/resources/platform", which, f), tmp, StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp, Path.of(HOME, "certs/current", f), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String served() throws Exception {
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[] {new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) {}
            public void checkServerTrusted(X509Certificate[] c, String a) {}
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        }}, null);
        HttpsURLConnection c = (HttpsURLConnection) URI.create("https://localhost:" + port + "/icgrtcore/services/Core/Core.wsdl")
                .toURL().openConnection();
        c.setSSLSocketFactory(ctx.getSocketFactory());
        c.setHostnameVerifier((h, s) -> true);
        assertEquals(200, c.getResponseCode());
        byte[] der = c.getServerCertificates()[0].getEncoded();
        c.disconnect();
        return HexFormat.ofDelimiter(":").withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(der));
    }

    private static String fingerprint(String which) throws Exception {
        String pem = Files.readString(Path.of("src/test/resources/platform", which, "fullchain.pem"));
        byte[] der = Base64.getDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", ""));
        return HexFormat.ofDelimiter(":").withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(der));
    }

    @Test
    void usesThePlatformCertificateAndReloadsIt() throws Exception {
        assertEquals(fingerprint("a"), served());
        var status = new ObjectMapper().readTree(Path.of(HOME, "status/x12-gateway.json").toFile());
        assertEquals(5, status.path("settingsRevision").asInt());
        assertTrue(status.path("tls").asBoolean());

        copy("b");
        String expected = fingerprint("b");
        String now = null;
        for (int i = 0; i < 60 && !expected.equals(now); i++) {
            Thread.sleep(1000);
            now = served();
        }
        assertEquals(expected, now, "the replaced certificate is served without a restart");
    }

    @Test
    void mapsInternalAddresses() throws Exception {
        Map<String, Object> p = PlatformEnvironment.properties(new ObjectMapper().readTree("""
                {"realm": "fhir", "addresses": {"gateway": "https://x12.example.org/icgrtcore/services/Core"},
                 "internal": {"fhirServer": "http://localhost:8080/fhir/", "keycloak": "http://localhost:8180"}}"""),
                Path.of(HOME), LogFactory.getLog(getClass()));
        assertEquals("http://localhost:8080/fhir", p.get("gateway.fhir.base-url"));
        assertEquals("http://localhost:8180/realms/fhir/protocol/openid-connect/token", p.get("gateway.oauth.token-url"));
        assertEquals("443", p.get("server.port"));
        assertEquals("false", p.get("platform.tls-active"));
    }
}
