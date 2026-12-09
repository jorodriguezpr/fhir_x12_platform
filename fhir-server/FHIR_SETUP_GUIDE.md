<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# HAPI FHIR JPA Server - Setup & Configuration Guide

## ✅ Current Status

**Server**: Running on http://localhost:8080  
**Database**: HL7FHIR (SQL Server 2019)  
**Version**: HAPI FHIR 8.8.0 | R4 | Java 17  
**Status**: Fully Operational

---

## 📊 Sample Resources Created

```
✓ Patients: 2 records
  - ID: 1051 (Daniel Navarro)
  - ID: 1052 (Andrew Collins)

✓ Practitioners: 1 record
  - ID: 1053 (Dr. Michael Johnson - MD)

✓ Observations: 1 record
  - ID: 1054 (Blood Pressure Measurement)
```

---

## 🌐 API Quick Reference

### Base Endpoints
- **FHIR API Root**: `http://localhost:8080/fhir/`
- **Metadata**: `http://localhost:8080/fhir/metadata`
- **Health Check**: `http://localhost:8080/actuator/health`
- **Main UI**: `http://localhost:8080/`

### Common Operations
```bash
# Get all patients
GET http://localhost:8080/fhir/Patient

# Get specific patient
GET http://localhost:8080/fhir/Patient/1052

# Search patients by family name
GET http://localhost:8080/fhir/Patient?family=Smith

# Get patient count
GET http://localhost:8080/fhir/Patient?_summary=count

# Create new resource
POST http://localhost:8080/fhir/[ResourceType]
Content-Type: application/fhir+json
{...JSON body...}

# Update resource
PUT http://localhost:8080/fhir/[ResourceType]/[ID]
Content-Type: application/fhir+json
{...JSON body...}

# Delete resource
DELETE http://localhost:8080/fhir/[ResourceType]/[ID]
```

---

## ⚙️ Recommended Features to Enable

### 1. **Full-Text Search (Elasticsearch)**
Enables advanced search capabilities across all text fields.

**To Enable in `application.yaml`:**
```yaml
spring:
  elasticsearch:
    uris: http://localhost:9200
    username: elastic
    password: elastic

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
      required_index_status: YELLOW
```

**Prerequisites**: Install and run Elasticsearch 8.x

---

### 2. **Subscriptions (Real-time Notifications)**
Allows clients to subscribe to resource updates.

**Already configured**, just enable by setting:**
```yaml
hapi:
  fhir:
    subscription:
      enabled: true
      channel_type:
        - rest-hook
        - websocket
```

**Use Cases**:
- Real-time alerts for new laboratory results
- Automatically notify systems when patient records are updated
- Push notifications to mobile apps

---

### 3. **Advanced Terminology Server**
Enables CodeSystem, ValueSet, and Concept Map operations.

**Current Status**: Enabled by default

**Configuration:**
```yaml
hapi:
  fhir:
    pre_expand_value_sets: true
    terminology_caching_enabled: true
```

---

### 4. **Clinical Reasoning (CQL/CDS Hooks)**
Execute Clinical Quality Language queries and decision support.

**To Enable:**
```yaml
hapi:
  fhir:
    cr:
      enabled: true                    # Clinical Reasoning
      caregaps:
        reporter: "default"
        section_author: "default"
      cql:
        use_embedded_libraries: true
```

---

### 5. **Master Patient Index (MPI) / MDM**
Automatically detect and link duplicate patient records.

**Status**: Enabled  
**To Configure:**
```yaml
hapi:
  fhir:
    mdm:
      enabled: true                   # Master Data Management
      auto_create_matching_links: true
```

---

### 6. **Bulk Data Export (FHIR Bulk API)**
Export entire patient cohorts or resource types efficiently.

**To Enable:**
```yaml
hapi:
  fhir:
    bulk_export_enabled: true
    bulk_import_enabled: true
    max_export_memory_in_mb: 500
```

---

### 7. **CORS (Cross-Origin Requests)**
Allow JavaScript applications to call your API from different domains.

**To Enable in Spring Boot:**
```yaml
cors:
  allowed_origins: "http://localhost:3000,http://yourdomain.com"
  allowed_methods: "GET,POST,PUT,DELETE,OPTIONS"
  allowed_headers: "Content-Type,Authorization"
  allow_credentials: true
```

---

### 8. **Authentication & Authorization**
Implement OAuth2 or OIDC for security.

**Configuration Example:**
```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: https://your-oidc-provider.com
          jwk-set-uri: https://your-oidc-provider.com/.well-known/jwks.json
```

---

### 9. **Logging & Monitoring**
Enable metrics and detailed request logging.

**To Enable:**
```yaml
management:
  endpoints:
    web:
      exposure:
        include: "health,metrics,prometheus,info"
  endpoint:
    metrics:
      enabled: true
    prometheus:
      enabled: true
```

**Access Metrics**: `http://localhost:8080/actuator/metrics`

---

### 10. **Performance Tuning**
Optimize database and cache settings.

**Connection Pool:**
```yaml
spring:
  datasource:
    hikari:
      maximum-pool-size: 20          # Increase for high concurrency
      minimum-idle: 5
      idle-timeout: 600000
```

**Query Caching:**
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

## 📄 Sample FHIR Resources to Create

### Condition (Diagnosis)
```json
{
  "resourceType": "Condition",
  "clinicalStatus": {
    "coding": [{
      "system": "http://terminology.hl7.org/CodeSystem/condition-clinical",
      "code": "active"
    }]
  },
  "subject": {
    "reference": "Patient/1052"
  },
  "code": {
    "coding": [{
      "system": "http://snomed.info/sct",
      "code": "44054006",
      "display": "Diabetes mellitus type II"
    }]
  }
}
```

### Medication
```json
{
  "resourceType": "Medication",
  "code": {
    "coding": [{
      "system": "http://www.nlm.nih.gov/research/umls/rxnorm",
      "code": "315677",
      "display": "Metformin 500 MG Oral Tablet"
    }]
  }
}
```

### Encounter (Office Visit)
```json
{
  "resourceType": "Encounter",
  "status": "finished",
  "class": {
    "system": "http://terminology.hl7.org/CodeSystem/v3-ActCode",
    "code": "AMB"
  },
  "type": [{
    "coding": [{
      "system": "http://www.ama-assn.org/go/cpt",
      "code": "99213",
      "display": "Office visit"
    }]
  }],
  "subject": {
    "reference": "Patient/1052"
  },
  "period": {
    "start": "2026-03-11T14:00:00Z",
    "end": "2026-03-11T14:30:00Z"
  }
}
```

---

## 🔧 Common Maintenance Tasks

### Verify Database Connectivity
```bash
sqlcmd -S "JORODRIG-AI" -U "laravel" -P "<password>" -d "HL7FHIR" `
  -Q "SELECT COUNT(*) as TableCount FROM information_schema.tables"
```

### Check Server Logs
```bash
# View recent application logs
Get-Content -Path "target/logs/application.log" -Tail 100
```

### Restart Server
```bash
# Stop: Ctrl+C in the terminal
# Start: mvn spring-boot:run -Pboot -DskipTests
```

### Database Backup
```bash
# SQL Server backup command
BACKUP DATABASE [HL7FHIR] TO DISK = 'C:\Backup\HL7FHIR_backup.bak'
```

---

## 📚 Supported FHIR R4 Resources

Your server supports 140+ FHIR R4 resources including:

**Patient Management**: Patient, RelatedPerson, Person, Group
**Providers**: Practitioner, PractitionerRole, Organization
**Clinical**: Observation, Condition, Procedure, MedicationStatement
**Medications**: Medication, MedicationRequest, MedicationAdministration
**Care Coordination**: Encounter, EpisodeOfCare, CareTeam, CarePlan
**Diagnostics**: DiagnosticReport, ServiceRequest, SpecimenCollection
**Documents**: DocumentReference, Composition
**Terminology**: CodeSystem, ValueSet, ConceptMap
**And many more...**

---

## 🔗 Useful Links

- **HAPI FHIR Documentation**: https://hapifhir.io/
- **FHIR R4 Specification**: https://www.hl7.org/fhir/R4/
- **RESTful API Guide**: https://www.hl7.org/fhir/R4/http.html
- **Search Parameters**: https://www.hl7.org/fhir/R4/search.html
- **LOINC (Lab Codes)**: https://loinc.org/
- **SNOMED CT (Clinical Codes)**: https://www.snomed.org/

---

## 🚀 Next Steps

1. ✅ **Create more sample resources** using the API examples above
2. ⚙️ **Enable desired features** by updating `application.yaml`
3. 🔒 **Implement authentication** for production security
4. 📊 **Set up monitoring** with Prometheus/Grafana
5. 🔄 **Configure HL7v2 integration** if needed for legacy systems
6. 📱 **Build client applications** using FHIR SDKs

---

**Generated**: March 11, 2026  
**Server Version**: 8.8.0  
**Database**: SQL Server 2019
