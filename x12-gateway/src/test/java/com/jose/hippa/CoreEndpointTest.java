// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import javax.xml.transform.Source;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.ws.test.server.MockWebServiceClient;
import org.springframework.ws.test.server.RequestCreators;
import org.springframework.xml.transform.StringSource;

import com.jose.hippa.fhir.TokenService;

/** The CORE SOAP endpoint in the Spring context: envelope checks, partner authentication, a full 270 -> 271. */
@SpringBootTest(properties = {"server.ssl.enabled=false", "spring.config.import=", "logging.file.name="})
class CoreEndpointTest {

    @TestConfiguration
    static class Data {
        @Bean
        @Primary
        FakePayerData fakePayerData() {
            return FakePayerData.sample();
        }
    }

    @Autowired
    ApplicationContext context;

    @Autowired
    FakePayerData data;

    @MockitoBean
    TokenService tokens;

    MockWebServiceClient client;

    @BeforeEach
    void setUp() {
        client = MockWebServiceClient.createClient(context);
        data.audits.clear();
        when(tokens.isPartner(anyString(), anyString())).thenReturn(false);
        when(tokens.isPartner("partner", "right")).thenReturn(true);
    }

    private static String envelope(String password, String body) {
        return "<soapenv:Envelope xmlns:soapenv=\"http://www.w3.org/2003/05/soap-envelope\" "
                + "xmlns:cor=\"http://www.caqh.org/SOAP/WSDL/CORERule2.2.0.xsd\">"
                + "<soapenv:Header><wsse:Security soapenv:mustUnderstand=\"1\" "
                + "xmlns:wsse=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\">"
                + "<wsse:UsernameToken><wsse:Username>partner</wsse:Username>"
                + "<wsse:Password Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText\">"
                + password + "</wsse:Password></wsse:UsernameToken></wsse:Security></soapenv:Header>"
                + "<soapenv:Body><cor:COREEnvelopeRealTimeRequest>" + body + "</cor:COREEnvelopeRealTimeRequest></soapenv:Body></soapenv:Envelope>";
    }

    private static String fields(String payloadType, String payload) {
        return (payloadType == null ? "" : "<PayloadType>" + payloadType + "</PayloadType>")
                + "<ProcessingMode>RealTime</ProcessingMode><PayloadID>id-1</PayloadID><TimeStamp>2026-12-08T10:00:00Z</TimeStamp>"
                + "<SenderID>SUBMITTER</SenderID><ReceiverID>RECEIVER</ReceiverID><CORERuleVersion>2.2.0</CORERuleVersion>"
                + "<Payload>" + payload + "</Payload>";
    }

    private String send(String soap) {
        AtomicReference<String> out = new AtomicReference<>();
        client.sendRequest(RequestCreators.withSoapEnvelope(new StringSource(soap)))
                .andExpect((request, response) -> {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    response.writeTo(bytes);
                    out.set(bytes.toString(StandardCharsets.UTF_8));
                });
        return out.get();
    }

    @Test
    void wrongPasswordGetsTheCoreAuthenticationFault() {
        String response = send(envelope("wrong", fields("X12_270_Request_005010X279A1", "x")));
        assertTrue(response.contains("<soapenv:Text xml:lang=\"en-US\">The security token could not be authenticated or authorized</soapenv:Text>"), response);
        assertTrue(response.contains("FailedAuthentication"), response);
    }

    @Test
    void missingPayloadType() {
        String response = send(envelope("right", fields(null, "x")));
        assertTrue(response.contains("<ErrorCode>PayloadTypeRequired</ErrorCode>"), response);
        assertTrue(response.contains("<ErrorMessage>The field PayloadType is required but was not provided</ErrorMessage>"), response);
    }

    @Test
    void unsupportedPayloadType() {
        String response = send(envelope("right", fields("X12_270_Request_005010X222A1", "x")));
        assertTrue(response.contains("<ErrorCode>PayloadTypeNotUnderstood</ErrorCode>"), response);
    }

    @Test
    void eligibilityInquiryIsAnswered() {
        String x12 = TranslationTest.envelope("HS", "270", "005010X279A1", "BHT*0022*13*REF0001*20260101*1200~"
                + "HL*1**20*1~NM1*PR*2*SAMPLE PAYER*****PI*990000001~HL*2*1*21*1~NM1*1P*2*SAMPLE CLINIC*****XX*1234567893~"
                + "HL*3*2*22*0~NM1*IL*1*DOE*JANE****MI*M0001~DMG*D8*19800101~EQ*30~");
        String response = send(envelope("right", fields("X12_270_Request_005010X279A1", x12)));
        assertTrue(response.contains("<PayloadType>X12_271_Response_005010X279A1</PayloadType>"), response);
        assertTrue(response.contains("<ErrorCode>Success</ErrorCode>"), response);
        assertTrue(response.contains("EB*1*IND*30*********W"), response);
        assertTrue(response.contains("<SenderID>RECEIVER</SenderID><ReceiverID>SUBMITTER</ReceiverID>"), response);
        assertTrue(response.startsWith("<soapenv:Envelope") || response.contains("<soapenv:Envelope"), response);
        assertEquals(1, data.audits.size());
        assertEquals("partner", data.audits.get(0).getAgentFirstRep().getWho().getDisplay());
        assertEquals("Patient/sub1", data.audits.get(0).getEntity().get(1).getWhat().getReference());
    }

    @SuppressWarnings("unused")
    private static Source source(String s) {
        return new StringSource(s);
    }
}
