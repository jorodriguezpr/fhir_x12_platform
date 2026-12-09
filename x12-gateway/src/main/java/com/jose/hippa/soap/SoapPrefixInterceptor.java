// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.soap;

import org.springframework.ws.context.MessageContext;
import org.springframework.ws.server.EndpointInterceptor;
import org.springframework.ws.soap.saaj.SaajSoapMessage;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Writes the SOAP 1.2 envelope with the {@code soapenv} prefix (CAQH CORE examples and test clients expect
 * {@code soapenv:Envelope}, {@code soapenv:Text xml:lang="en-US"} in faults). Must be the first interceptor
 * so it also runs on faults raised by the interceptors after it.
 */
public class SoapPrefixInterceptor implements EndpointInterceptor {

    static final String SOAP12 = "http://www.w3.org/2003/05/soap-envelope";

    @Override
    public boolean handleRequest(MessageContext context, Object endpoint) {
        return true;
    }

    @Override
    public boolean handleResponse(MessageContext context, Object endpoint) {
        rename(context);
        return true;
    }

    @Override
    public boolean handleFault(MessageContext context, Object endpoint) {
        rename(context);
        return true;
    }

    @Override
    public void afterCompletion(MessageContext context, Object endpoint, Exception ex) {
        // nothing to do
    }

    private static void rename(MessageContext context) {
        if (!context.hasResponse() || !(context.getResponse() instanceof SaajSoapMessage msg)) {
            return;
        }
        Document doc = msg.getDocument();
        if (doc != null && doc.getDocumentElement() != null) {
            prefix(doc.getDocumentElement());
        }
    }

    private static void prefix(Element e) {
        if (SOAP12.equals(e.getNamespaceURI())) {
            e.setPrefix("soapenv");
        }
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element child) {
                prefix(child);
            }
        }
    }
}
