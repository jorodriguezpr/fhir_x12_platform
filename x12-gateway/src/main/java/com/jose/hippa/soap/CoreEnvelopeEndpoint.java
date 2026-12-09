// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.soap;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ws.context.MessageContext;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * CAQH CORE Rule 2.2.0 real-time endpoint (SOAP 1.2, {@code COREEnvelopeRealTimeRequest}). Checks the
 * envelope fields in the order CORE lists them, then hands the X12 payload to {@link X12Processor}.
 * The envelope's child elements are unqualified (the CORE schema has no elementFormDefault).
 */
@Endpoint
public class CoreEnvelopeEndpoint {

    public static final String NAMESPACE = "http://www.caqh.org/SOAP/WSDL/CORERule2.2.0.xsd";
    private static final Logger log = LoggerFactory.getLogger(CoreEnvelopeEndpoint.class);

    private final X12Processor processor;
    private final AuditRecorder audit;

    public CoreEnvelopeEndpoint(X12Processor processor, AuditRecorder audit) {
        this.processor = processor;
        this.audit = audit;
    }

    /** The CORE operation RealTimeTransaction (any SOAP action is accepted). */
    @PayloadRoot(namespace = NAMESPACE, localPart = "COREEnvelopeRealTimeRequest")
    @ResponsePayload
    public Element realTime(@RequestPayload Element request, MessageContext context) {
        return handle(request, context);
    }

    private Element handle(Element request, MessageContext context) {
        String payloadType = child(request, "PayloadType");
        String mode = child(request, "ProcessingMode");
        String payloadId = child(request, "PayloadID");
        String timeStamp = child(request, "TimeStamp");
        String senderId = child(request, "SenderID");
        String receiverId = child(request, "ReceiverID");
        String ruleVersion = child(request, "CORERuleVersion");
        String payload = child(request, "Payload");
        String partner = (String) context.getProperty(PartnerAuthInterceptor.PARTNER);

        Response r = new Response(receiverId, senderId);
        if (!"RealTime".equals(trim(mode))) {
            r.error("", "ProcessingModeNotSupported", "Illegal ProcessingMode in the incoming request");
        } else if (blank(payloadType)) {
            r.error("", "PayloadTypeRequired", "The field PayloadType is required but was not provided");
        } else if (!X12Processor.supported(trim(payloadType))) {
            r.error("", "PayloadTypeNotUnderstood", "PayloadType not currently supported for RealTime processing");
        } else {
            String responseType = X12Processor.responseType(trim(payloadType));
            if (blank(payloadId)) {
                r.error(responseType, "PayloadIDRequired", "The field PayloadID is required but was not provided");
            } else if (blank(timeStamp)) {
                r.error(responseType, "TimeStampRequired", "The field TimeStamp is required but was not provided");
            } else if (blank(senderId)) {
                r.error(responseType, "SenderIDRequired", "The field SenderID is required but was not provided");
            } else if (blank(receiverId)) {
                r.error(responseType, "ReceiverIDRequired", "The field ReceiverID is required but was not provided");
            } else if (blank(ruleVersion)) {
                r.error(responseType, "CORERuleVersionRequired", "The field CORERuleVersion is required but was not provided");
            } else if (blank(payload)) {
                r.error(responseType, "PayloadRequired", "The field Payload is required but was not provided");
            } else {
                X12Processor.Result result = processor.process(trim(payloadType), payload);
                r.success(result.payloadType(), result.payload());
                audit.record(partner, trim(payloadType), payloadId, result.payloadType(), "Success", result.patients());
                log.info("CORE {} from {} answered with {}", trim(payloadType), partner, result.payloadType());
                return r.toElement();
            }
        }
        audit.record(partner, trim(payloadType), payloadId, null, r.errorCode, List.of());
        log.info("CORE request from {} rejected: {}", partner, r.errorCode);
        return r.toElement();
    }

    /** The response envelope, element order as in the CORE schema. */
    private static final class Response {
        private final String senderId;
        private final String receiverId;
        private String payloadType = "";
        private String payload = "";
        private String errorCode = "Success";
        private String errorMessage = "";

        Response(String requestReceiver, String requestSender) {
            this.senderId = requestReceiver == null ? "" : requestReceiver.trim();
            this.receiverId = requestSender == null ? "" : requestSender.trim();
        }

        void error(String type, String code, String message) {
            payloadType = type;
            errorCode = code;
            errorMessage = message;
        }

        void success(String type, String x12) {
            payloadType = type;
            payload = x12;
        }

        Element toElement() {
            Document doc = newDocument();
            // prefixed root: its unqualified children then serialize as plain <ErrorCode> (no xmlns="")
            Element root = doc.createElementNS(NAMESPACE, "cor:COREEnvelopeRealTimeResponse");
            doc.appendChild(root);
            add(doc, root, "PayloadType", payloadType);
            add(doc, root, "ProcessingMode", "RealTime");
            add(doc, root, "PayloadID", UUID.randomUUID().toString());
            add(doc, root, "TimeStamp", OffsetDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            add(doc, root, "SenderID", senderId);
            add(doc, root, "ReceiverID", receiverId);
            add(doc, root, "CORERuleVersion", "2.2.0");
            add(doc, root, "Payload", payload);
            add(doc, root, "ErrorCode", errorCode);
            add(doc, root, "ErrorMessage", errorMessage);
            return root;
        }

        private static void add(Document doc, Element parent, String name, String text) {
            Element e = doc.createElementNS(null, name);
            e.setTextContent(text == null ? "" : text);
            parent.appendChild(e);
        }
    }

    private static Document newDocument() {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            return f.newDocumentBuilder().newDocument();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String child(Element parent, String localName) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && localName.equals(e.getLocalName() != null ? e.getLocalName() : e.getNodeName())) {
                return e.getTextContent();
            }
        }
        return null;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }
}
