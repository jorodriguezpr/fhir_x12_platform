// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.soap;

import java.util.Iterator;
import java.util.Locale;

import javax.xml.namespace.QName;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ws.context.MessageContext;
import org.springframework.ws.soap.SoapBody;
import org.springframework.ws.soap.SoapFault;
import org.springframework.ws.soap.SoapHeader;
import org.springframework.ws.soap.SoapHeaderElement;
import org.springframework.ws.soap.SoapMessage;
import org.springframework.ws.soap.server.SoapEndpointInterceptor;
import org.springframework.ws.soap.soap12.Soap12Fault;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.jose.hippa.fhir.TokenService;

/**
 * WS-Security UsernameToken check required by CAQH CORE: the {@code wsse:Security} header must carry a
 * UsernameToken with a PasswordText password of a Keycloak user that has the partner role. Anything else is
 * answered with the CORE authentication fault (Sender / wsse:FailedAuthentication).
 */
public class PartnerAuthInterceptor implements SoapEndpointInterceptor {

    /** MessageContext property with the authenticated partner's user name. */
    public static final String PARTNER = "x12.partner";
    public static final String WSSE = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";
    public static final String FAULT_TEXT = "The security token could not be authenticated or authorized";
    private static final String PASSWORD_TEXT =
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText";
    private static final Logger log = LoggerFactory.getLogger(PartnerAuthInterceptor.class);

    private final TokenService tokens;

    public PartnerAuthInterceptor(TokenService tokens) {
        this.tokens = tokens;
    }

    @Override
    public boolean understands(SoapHeaderElement header) {
        return WSSE.equals(header.getName().getNamespaceURI()) && "Security".equals(header.getName().getLocalPart());
    }

    @Override
    public boolean handleRequest(MessageContext context, Object endpoint) throws Exception {
        String[] credentials = credentials((SoapMessage) context.getRequest());
        boolean ok;
        try {
            ok = credentials != null && tokens.isPartner(credentials[0], credentials[1]);
        } catch (IllegalStateException e) {
            log.error("Partner sign-in could not be checked: {}", e.getMessage());
            ok = false;
        }
        if (ok) {
            context.setProperty(PARTNER, credentials[0]);
            return true;
        }
        log.info("CORE request with invalid credentials{}", credentials == null ? " (no UsernameToken)" : "");
        SoapBody body = ((SoapMessage) context.getResponse()).getSoapBody();
        SoapFault fault = body.addClientOrSenderFault(FAULT_TEXT, Locale.US);
        if (fault instanceof Soap12Fault f12) {
            f12.addFaultSubcode(new QName(WSSE, "FailedAuthentication", "wsse"));
        }
        return false;
    }

    /** [user, password] from wsse:Security/wsse:UsernameToken with a PasswordText password, or null. */
    static String[] credentials(SoapMessage request) {
        SoapHeader header = request.getSoapHeader();
        if (header == null) {
            return null;
        }
        Iterator<SoapHeaderElement> it = header.examineHeaderElements(new QName(WSSE, "Security"));
        while (it.hasNext()) {
            SoapHeaderElement security = it.next();
            if (!(security.getSource() instanceof javax.xml.transform.dom.DOMSource dom) || !(dom.getNode() instanceof Element sec)) {
                continue;
            }
            Element token = first(sec, "UsernameToken");
            if (token == null) {
                continue;
            }
            Element user = first(token, "Username");
            Element password = first(token, "Password");
            if (user == null || password == null) {
                continue;
            }
            String type = password.getAttribute("Type");
            if (!type.isEmpty() && !PASSWORD_TEXT.equals(type)) {
                continue; // only PasswordText is allowed by CORE
            }
            return new String[] {user.getTextContent().trim(), password.getTextContent()};
        }
        return null;
    }

    private static Element first(Element parent, String localName) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && WSSE.equals(e.getNamespaceURI()) && localName.equals(e.getLocalName())) {
                return e;
            }
        }
        return null;
    }

    @Override
    public boolean handleResponse(MessageContext context, Object endpoint) {
        return true;
    }

    @Override
    public boolean handleFault(MessageContext context, Object endpoint) {
        return true;
    }

    @Override
    public void afterCompletion(MessageContext context, Object endpoint, Exception ex) {
        // nothing to do
    }
}
