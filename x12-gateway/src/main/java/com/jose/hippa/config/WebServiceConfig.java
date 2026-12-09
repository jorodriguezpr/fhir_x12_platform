// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.config;

import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.config.annotation.EnableWs;
import org.springframework.ws.config.annotation.WsConfigurer;
import org.springframework.ws.server.EndpointInterceptor;
import org.springframework.ws.soap.SoapVersion;
import org.springframework.ws.soap.saaj.SaajSoapMessageFactory;
import org.springframework.ws.transport.http.MessageDispatcherServlet;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;
import org.springframework.xml.xsd.XsdSchema;

import com.jose.hippa.fhir.TokenService;
import com.jose.hippa.soap.PartnerAuthInterceptor;
import com.jose.hippa.soap.SoapPrefixInterceptor;

/** SOAP 1.2 at /icgrtcore/services/Core (CAQH CORE Rule 2.2.0); WSDL at /icgrtcore/services/Core/Core.wsdl. */
@EnableWs
@Configuration
@EnableConfigurationProperties(GatewayProperties.class)
public class WebServiceConfig implements WsConfigurer {

    private final TokenService tokens;

    public WebServiceConfig(TokenService tokens) {
        this.tokens = tokens;
    }

    @Bean
    public ServletRegistrationBean<MessageDispatcherServlet> messageDispatcherServlet(ApplicationContext context) {
        MessageDispatcherServlet servlet = new MessageDispatcherServlet();
        servlet.setApplicationContext(context);
        servlet.setTransformWsdlLocations(true);
        return new ServletRegistrationBean<>(servlet, "/icgrtcore/services/Core/*", "/icgrtcore/services/Core");
    }

    @Bean
    public SaajSoapMessageFactory messageFactory() {
        SaajSoapMessageFactory factory = new SaajSoapMessageFactory();
        factory.setSoapVersion(SoapVersion.SOAP_12);
        return factory;
    }

    @Bean(name = "Core")
    public DefaultWsdl11Definition coreWsdl(XsdSchema coreSchema) {
        DefaultWsdl11Definition d = new DefaultWsdl11Definition();
        d.setPortTypeName("CORETransactions");
        d.setLocationUri("/icgrtcore/services/Core");
        d.setTargetNamespace("http://www.caqh.org/SOAP/WSDL/");
        d.setSchema(coreSchema);
        d.setCreateSoap11Binding(false);
        d.setCreateSoap12Binding(true);
        return d;
    }

    @Bean
    public XsdSchema coreSchema() {
        return new SimpleXsdSchema(new ClassPathResource("wsdl/CORERule2.2.0.xsd"));
    }

    @Override
    public void addInterceptors(List<EndpointInterceptor> interceptors) {
        // first: also rewrites the faults raised by the authentication check
        interceptors.add(new SoapPrefixInterceptor());
        interceptors.add(new PartnerAuthInterceptor(tokens));
    }
}
