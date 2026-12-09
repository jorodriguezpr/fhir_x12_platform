<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# Advanced HAPI FHIR Configuration Guide

## How to Enable Additional Features

All configurations are made in: `src/main/resources/application.yaml`

---

## 1. Enable Full-Text Search with Elasticsearch

### Step 1: Install Elasticsearch
```bash
# Download and run Elasticsearch (Docker recommended)
docker run -d -p 9200:9200 -e "discovery.type=single-node" docker.elastic.co/elasticsearch/elasticsearch:8.5.0
```

### Step 2: Update application.yaml
```yaml
spring:
  elasticsearch:
    uris: http://localhost:9200
    username: elastic
    password: changeme

spring:
  jpa:
    properties:
      hibernate:
        search:
          enabled: true
          backend:
            type: elasticsearch
            protocol: http
            analysis:
              configurer: ca.uhn.fhir.jpa.search.HapiHSearchAnalysisConfigurers$HapiElasticsearchAnalysisConfigurer

hapi:
  fhir:
    elasticsearch:
      enabled: true
```

### Step 3: Restart Server
```bash
mvn spring-boot:run -Pboot -DskipTests
```

### Step 4: Test Search
```bash
curl "http://localhost:8080/fhir/Patient?name:contains=Smith"
```

---

## 2. Enable Subscriptions (Real-time Notifications)

### Configuration
```yaml
hapi:
  fhir:
    subscription:
      enabled: true
      channel_type:
        - rest-hook
        - websocket
        - email
    resthook_details:
      enabled: true
    websocket_details:
      enabled: true
```

### Create a Subscription
```json
POST /fhir/Subscription

{
  "resourceType": "Subscription",
  "status": "active",
  "reason": "Monitor new lab results",
  "criteria": "Observation?code=http://loinc.org|2345-7",
  "channel": {
    "type": "rest-hook",
    "endpoint": "http://localhost:9000/fhir-updates",
    "payload": "application/fhir+json",
    "header": ["Authorization: Bearer abc123"]
  }
}
```

---

## 3. Enable Bulk Data Export (FHIR Bulk Data API)

### Configuration
```yaml
hapi:
  fhir:
    bulk_export_enabled: true
    bulk_import_enabled: true
    bulk_export_expiry_hours: 1
    bulk_export_page_size: 10000
    max_export_memory_in_mb: 500
```

### Export All Patients
```bash
# Start export
POST /fhir/$export
Accept: application/fhir+json

# Get status
GET /fhir/$export-poll-status?[_outputFormat]

# Download results
GET [output_url]
```

---

## 4. Enable Clinical Reasoning (CQL/CDS Hooks)

### Configuration
```yaml
hapi:
  fhir:
    cr:
      enabled: true
      caregaps:
        enabled: true
        reporter: "default"
        section_author: "default"
      cql:
        use_embedded_libraries: true
        compiler:
          error_level: Info
          enable_annotations: true
```

### Run a CQL Query
```json
POST /fhir/$cql

{
  "library": {
    "url": "http://mylib.org/library",
    "version": "1.0"
  },
  "expression": "Active Diabetic Patients"
}
```

---

## 5. Enable Master Data Management (Patient Deduplication)

### Configuration
```yaml
hapi:
  fhir:
    mdm:
      enabled: true
      auto_create_matching_links: true
      partition_managing_hapi_version: false
      mdm_rules: classpath:mdm-rules.json
```

### Custom MDM Rules (mdm-rules.json)
```json
{
  "version": "1",
  "matcherConf": [
    {
      "algorithm": "EXACT",
      "resourceType": "Patient",
      "identifiers": []
    }
  ],
  "fieldMatchers": [
    {
      "name": "givenName",
      "resourceType": "Patient",
      "resourcePath": "name.given"
    },
    {
      "name": "familyName",
      "resourceType": "Patient",
      "resourcePath": "name.family"
    },
    {
      "name": "dateOfBirth",
      "resourceType": "Patient",
      "resourcePath": "birthDate"
    }
  ],
  "matchRules": [
    {
      "matchResultType": "MATCH",
      "score": 10.0,
      "vector": [0, 0, 0],
      "algorithm": "EXACT"
    }
  ]
}
```

---

## 6. Enable Terminology Pre-expansion

### Configuration
```yaml
hapi:
  fhir:
    pre_expand_value_sets: true
    pre_expand_max_expansion_size: 10000
    terminology_caching_enabled: true
    caching_config:
      expire_after_write_minutes: 60
      max_entries: 10000
```

---

## 7. Configure CORS (Cross-Origin Requests)

### Add CORS Configuration Class
In `src/main/java/ca/uhn/fhir/jpa/starter/config/`:

Create `CorsConfig.java`:
```java
package ca.uhn.fhir.jpa.starter.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CorsConfig implements WebMvcConfigurer {
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/fhir/**")
            .allowedOrigins("http://localhost:3000", "https://yourdomain.com")
            .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
            .allowedHeaders("*")
            .allowCredentials(true)
            .maxAge(3600);
    }
}
```

---

## 8. Enable Enhanced Logging

### Configuration
```yaml
logging:
  level:
    root: INFO
    ca.uhn.fhir: DEBUG
    org.hibernate.SQL: DEBUG
    org.hibernate.type.descriptor.sql.BasicBinder: TRACE

  file:
    name: ./target/hapi-fhir.log
    max-size: 100MB
    max-history: 10
```

### Monitor Logs
```bash
tail -f ./target/hapi-fhir.log
```

---

## 9. Enable Monitoring and Metrics

### Configuration
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,metrics,prometheus,info,loggers
    enabled-by-default: true
  endpoint:
    health:
      enabled: true
      show-details: always
    metrics:
      enabled: true
    prometheus:
      enabled: true
  metrics:
    export:
      prometheus:
        enabled: true
```

### Access Metrics
```bash
# Overall health
curl http://localhost:8080/actuator/health

# Prometheus metrics
curl http://localhost:8080/actuator/prometheus

# Specific metric
curl http://localhost:8080/actuator/metrics/http.server.requests
```

---

## 10. Performance Tuning

### Database Connection Pool
```yaml
spring:
  datasource:
    hikari:
      maximum-pool-size: 20         # For high-concurrency production
      minimum-idle: 5
      idle-timeout: 600000
      max-lifetime: 1800000
      connection-timeout: 30000
```

### Hibernate Batch Processing
```yaml
spring:
  jpa:
    properties:
      hibernate:
        jdbc:
          batch_size: 20              # Batch inserts for better performance
          fetch_size: 50
        order_inserts: true
        order_updates: true
```

### Caching
```yaml
spring:
  jpa:
    properties:
      hibernate:
        cache:
          use_query_cache: true
          use_second_level_cache: true
          region:
            factory_class: org.hibernate.cache.jcache.JCacheRegionFactory
```

---

## 11. Setup Scheduled Tasks

### Enable DAO Scheduling
```yaml
hapi:
  fhir:
    scheduling_disabled: false
    
    # Reindex parameters (background task)
    reindex_page_size: 100
    
    # Expunge settings
    expunge_enabled: true
    expunge_everything_enabled: true
```

---

## 12. Configure Security & Authentication

### OAuth2 Integration
```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: https://your-auth-server.com
          jwk-set-uri: https://your-auth-server.com/.well-known/jwks.json
```

### Create Security Configuration
```java
package ca.uhn.fhir.jpa.starter.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.authorizeRequests()
            .antMatchers("/fhir/**").authenticated()
            .and()
            .oauth2ResourceServer()
            .jwt();
        return http.build();
    }
}
```

---

## Quick Configuration Template

```yaml
# Complete advanced configuration example

spring:
  datasource:
    hikari:
      maximum-pool-size: 20
  
  elasticsearch:
    uris: http://localhost:9200
    username: elastic
    password: changeme
  
  jpa:
    properties:
      hibernate:
        dialect: org.hibernate.dialect.SQLServerDialect
        search:
          enabled: true
          backend:
            type: elasticsearch
            protocol: http
        jdbc:
          batch_size: 20

hapi:
  fhir:
    fhir_version: R4
    openapi_enabled: true
    subscription:
      enabled: true
      channel_type:
        - rest-hook
        - websocket
    bulk_export_enabled: true
    bulk_import_enabled: true
    mdm:
      enabled: true
    pre_expand_value_sets: true
    cr:
      enabled: true

management:
  endpoints:
    web:
      exposure:
        include: health,metrics,prometheus,info
  metrics:
    export:
      prometheus:
        enabled: true

logging:
  level:
    ca.uhn.fhir: DEBUG
  file:
    name: ./target/hapi-fhir.log
```

---

## Deployment Checklist

- [ ] Configure production database (SQL Server connection pooling)
- [ ] Enable authentication/authorization
- [ ] Set up CORS for frontend applications
- [ ] Enable Elasticsearch for advanced search
- [ ] Configure logging and monitoring
- [ ] Set up backup strategy for database
- [ ] Test bulk export/import
- [ ] Implement subscription handlers
- [ ] Configure SSL/TLS certificates
- [ ] Set resource limits and rate limiting
- [ ] Test disaster recovery procedures
- [ ] Document custom extensions

---

**For more info**: https://hapifhir.io/hapi-fhir/docs/security/introduction.html
