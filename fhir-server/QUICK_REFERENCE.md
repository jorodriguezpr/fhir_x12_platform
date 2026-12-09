<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# HAPI FHIR JPA Server - Complete Documentation Index

## 📁 Documentation Files Overview

Your HAPI FHIR JPA Server implementation now includes complete documentation. This file serves as your index.

---

## 🚀 Getting Started (Start Here)

### **File: FHIR_SETUP_GUIDE.md**
**Purpose**: Quick reference for immediate tasks  
**Read this first if you want to:**
- Check server status and API endpoints
- Create your first FHIR resources
- Understand the database schema
- Get quick access to common operations
- Learn about core features

### **Key Topics:**
- Server Status & Health Check
- API Endpoints (FHIR Base URL, Metadata)
- Sample Resources (Patient, Practitioner, Observation)
- Common CRUD Operations
- Feature Enablement Quick Links
- Maintenance Tasks

---

## 🧪 Testing & Validation

### **File: FHIR_TEST_COMMANDS.md**
**Purpose**: Ready-to-use PowerShell and curl commands  
**Read this when you want to:**
- Test the API without writing code
- Retrieve specific resource types
- Perform CRUD operations
- Verify data persistence
- Run sample queries
- Check HTTP status codes

### **Key Topics:**
- Retrieve Operations (GET)
- Create Operations (POST)
- Search Queries (with parameters)
- Update Operations (PUT)
- Status Code Reference
- Performance Testing Commands

---

## 🏥 Payer/Insurance Operations

### **File: PAYER_API_GUIDE.md**
**Purpose**: Complete reference for healthcare insurance workflows  
**Read this when you want to:**
- Understand payer domain resources
- Implement coverage verification
- Submit and track claims
- Process payments and EOBs
- Create billing workflows
- Implement real-world insurance scenarios

### **Key Topics (6 Core Resources):**

1. **Organization** - Insurance companies and providers
2. **Coverage** - Insurance plans and eligibility  
3. **Claim** - Healthcare service requests
4. **ExplanationOfBenefit (EOB)** - Payment details and adjudication
5. **Account** - Patient billing accounts
6. **Invoice** - Payment requests and statements

### **Additional Topics:**
- Adjudication Categories & Codes
- Payment Calculation Examples
- 6 Common Workflows
- Search Parameters
- Real-World Scenarios
- Security Considerations
- Best Practices

---

### **File: PAYER_TEST_COMMANDS.md**
**Purpose**: Practical test scripts for payer operations  
**Read this when you want to:**
- Verify payer functionality
- Test coverage checking
- Submit test claims
- Generate reports
- Monitor claim processing
- Run batch operations

### **Key Topics:**
- Member Eligibility Checks
- Claim Submission & Tracking
- EOB Retrieval & Analysis
- Payment Reporting
- PowerShell Scripts for:
  - Daily Claims Processing
  - Monthly Reports
  - Payment Summaries
  - Claim Status Monitoring
- Integration Patterns

---

## ⚙️ Advanced Configuration

### **File: ADVANCED_CONFIGURATION.md**
**Purpose**: Step-by-step guides for production features  
**Read this when you want to:**
- Enable Elasticsearch for search optimization
- Set up real-time subscriptions
- Configure bulk data export
- Implement clinical reasoning (CQL)
- Enable Master Data Management (MDM)
- Set up security & authentication
- Configure monitoring & logging

### **Key Topics (12 Features):**

1. **Elasticsearch Integration** - Full-text search capability
2. **Subscriptions** - Real-time event notifications
3. **Bulk Data Export** - FHIR $export operation
4. **Terminology Pre-Expansion** - Performance optimization
5. **Clinical Reasoning** - CQL query support
6. **Master Data Management (MDM)** - Patient deduplication
7. **CORS Configuration** - Cross-origin requests
8. **OAuth2 Security** - Identity & access control
9. **Enhanced Logging** - Audit trail & debugging
10. **Monitoring & Metrics** - Prometheus integration
11. **Performance Tuning** - Optimization parameters
12. **Deployment Checklist** - Pre-production verification

---

## 📊 File Structure & Location

```
c:\JavaProjects\hapi-fhir-jpaserver-master\
├── FHIR_SETUP_GUIDE.md              (Setup & Quick Start)
├── FHIR_TEST_COMMANDS.md            (General Testing)
├── PAYER_API_GUIDE.md               (Insurance Workflows)
├── PAYER_TEST_COMMANDS.md           (Payer Testing)
├── QUICK_REFERENCE.md               (This File)
├── src/main/resources/
│   └── application.yaml             (Database Config)
└── [Docker, Maven, and other files]
```

---

## 🔗 Resource Navigation

### By Use Case

**I want to...**

| Task | File | Section |
|------|------|---------|
| Check if server is running | FHIR_SETUP_GUIDE.md | Server Status & Health Check |
| Create a patient | FHIR_TEST_COMMANDS.md | Create Patient Resources |
| Test all endpoints | FHIR_TEST_COMMANDS.md | Basic CRUD Operations |
| Check patient coverage | PAYER_TEST_COMMANDS.md | Member Eligibility Check |
| Submit a claim | PAYER_API_GUIDE.md | Workflow: Claim Submission |
| Process EOBs | PAYER_TEST_COMMANDS.md | Script: Retrieve Payment Summary |
| Get monthly report | PAYER_TEST_COMMANDS.md | Script: Monthly Claims Report |
| Enable Elasticsearch | ADVANCED_CONFIGURATION.md | Enable Elasticsearch |
| Set up OAuth2 | ADVANCED_CONFIGURATION.md | Implement OAuth2 Integration |
| Monitor performance | ADVANCED_CONFIGURATION.md | Enable Monitoring and Metrics |
| Bulk export data | ADVANCED_CONFIGURATION.md | Enable Bulk Data Export |

### By Technology

| Feature | File |
|---------|------|
| Database (SQL Server) | FHIR_TEST_COMMANDS.md |
| API Endpoints | FHIR_SETUP_GUIDE.md |
| FHIR Resources | PAYER_API_GUIDE.md |
| Elasticsearch | ADVANCED_CONFIGURATION.md |
| OAuth2/Security | ADVANCED_CONFIGURATION.md |
| Monitoring | ADVANCED_CONFIGURATION.md |
| Subscriptions | ADVANCED_CONFIGURATION.md |

---

## 🎯 Recommended Reading Order

### For Healthcare Providers:
1. FHIR_SETUP_GUIDE.md (overview)
2. FHIR_TEST_COMMANDS.md (testing basics)
3. PAYER_API_GUIDE.md (integration points)

### For Payer/Insurance Companies:
1. FHIR_SETUP_GUIDE.md (overview)
2. PAYER_API_GUIDE.md (core workflows)
3. PAYER_TEST_COMMANDS.md (implementation)
4. ADVANCED_CONFIGURATION.md (production setup)

### For DevOps/Infrastructure Teams:
1. FHIR_SETUP_GUIDE.md (architecture)
2. ADVANCED_CONFIGURATION.md (all sections)
3. Dockerfile, docker-compose.yml (deployment)

### For Database Administrators:
1. FHIR_SETUP_GUIDE.md (Database Schema Overview)
2. src/main/resources/application.yaml (connection config)
3. ADVANCED_CONFIGURATION.md (Monitoring & Performance)

---

## 🔑 Key Endpoints

All endpoints are relative to base URL: `http://localhost:8080/fhir/`

### Patient & Provider Resources
```
GET    /Patient                    - List all patients
GET    /Patient/{id}               - Get specific patient
POST   /Patient                    - Create new patient
GET    /Practitioner               - List practitioners
GET    /Observation                - Get vital signs, labs
```

### Payer/Insurance Resources
```
GET    /Organization               - Insurers, providers
GET    /Coverage                   - Insurance policies
GET    /Claim                      - Healthcare claims
GET    /ExplanationOfBenefit       - Payment details
GET    /Account                    - Billing accounts
GET    /Invoice                    - Payment invoices
```

### System Operations
```
GET    /metadata                   - FHIR Metadata (CapabilityStatement)
GET    /                           - Server root
POST   [any resource]              - Create resource
GET    [resource]?[param]=[value] - Search with parameters
```

---

## 💾 Current Database Status

**Database Type**: Microsoft SQL Server 2019  
**Database Name**: HL7FHIR  
**Tables Created**: 58 (auto-generated by Hibernate)  
**Connection**: JORODRIG-AI:1433  

**Resources Currently Created**:
- ✅ 2 Patients
- ✅ 1 Practitioner
- ✅ 1 Observation (vital signs)
- ✅ 1 Organization (payer)
- ✅ 1 Coverage (insurance policy)
- ✅ 1 Claim
- ✅ 1 ExplanationOfBenefit
- ✅ 1 Account
- ✅ 1 Invoice

---

## 🔐 Security Considerations

**Current Status**: Development/Test Configuration

**Recommended for Production**:
- [ ] Enable OAuth2 (see ADVANCED_CONFIGURATION.md)
- [ ] Configure HTTPS/TLS
- [ ] Enable audit logging
- [ ] Implement role-based access control
- [ ] Set up database encryption
- [ ] Enable API rate limiting
- [ ] Configure firewall rules

**See**: ADVANCED_CONFIGURATION.md → "Implement OAuth2 Integration" section

---

## 📈 Performance Optimization

**Current Configuration**:
- HikariCP connection pool: 10 connections
- Batch size: 20 records
- Database: SQL Server 2019

**For Large-Scale Deployments**:
1. Enable Elasticsearch (see ADVANCED_CONFIGURATION.md)
2. Implement caching layer
3. Optimize search parameters
4. Use bulk operations
5. Enable monitoring (see ADVANCED_CONFIGURATION.md)

---

## 🐛 Troubleshooting Quick Links

**Problem** | **Solution**
-----------|-------------
Server won't start | FHIR_SETUP_GUIDE.md → Server Status troubleshooting
Can't connect to database | Check application.yaml database config
400 Bad Request on POST | PAYER_TEST_COMMANDS.md → Troubleshooting section
Slow queries | ADVANCED_CONFIGURATION.md → Performance Tuning
Need real-time updates | ADVANCED_CONFIGURATION.md → Enable Subscriptions
Want to search large datasets | ADVANCED_CONFIGURATION.md → Enable Elasticsearch

---

## 🚀 Next Steps

**Immediate (This Week)**:
- [ ] Run PAYER_TEST_COMMANDS.md scripts to verify functionality
- [ ] Create additional test resources
- [ ] Generate sample data for your use case

**Short Term (This Month)**:
- [ ] Enable OAuth2 for basic security
- [ ] Set up logging and monitoring
- [ ] Configure Elasticsearch for search

**Medium Term (Q2)**:
- [ ] Enable subscriptions for real-time updates
- [ ] Implement bulk export for reporting
- [ ] Set up automated backups

**Long Term (Q3+)**:
- [ ] Master Data Management (MDM) for duplicate detection
- [ ] Clinical reasoning (CQL) for decision support
- [ ] Analytics and business intelligence

---

## 📞 Common Questions

**Q: Where do I find API documentation?**  
A: Official HAPI FHIR docs at https://hapifhir.io/. Your resources are tested here.

**Q: How do I reset the database?**  
A: Stop the server, backup SQL Server database, truncate tables, restart server.

**Q: Can I use this in production?**  
A: Yes, with ADVANCED_CONFIGURATION.md security setup. Currently development-level config.

**Q: What FHIR version are we using?**  
A: FHIR R4 (v4.0.1). All resources follow R4 specification.

**Q: How do I export data?**  
A: ADVANCED_CONFIGURATION.md → "Enable Bulk Data Export" section

**Q: Can I integrate my EHR system?**  
A: Yes, use REST API endpoints with OAuth2 (see ADVANCED_CONFIGURATION.md)

---

## 📚 FHIR Standards Reference

**Profile**: HL7 FHIR Release 4 (v4.0.1)  
**Base URL**: http://hl7.org/fhir/  
**Coding Systems Used**:
- ICD-10-CM (diagnoses): http://hl7.org/fhir/sid/icd-10-cm
- CPT (procedures): http://www.ama-assn.org/go/cpt
- SNOMED CT (concepts): http://snomed.info/sct
- LOINC (tests): http://loinc.org

---

## 📋 Maintenance Schedule

**Daily**:
- Monitor application logs
- Check database connection health
- Process daily claims (if applicable)

**Weekly**:
- Review API metrics
- Backup database
- Check disk space

**Monthly**:
- Generate claims reports
- Review authentication logs
- Update security patches

**Quarterly**:
- Performance tuning review
- Disaster recovery test
- Update documentation

---

## 📞 Support Resources

1. **HAPI FHIR Official**: https://hapifhir.io/
2. **HL7 FHIR Standard**: https://www.hl7.org/fhir/
3. **This Documentation**: See files listed above
4. **Test Endpoints**: Use FHIR_TEST_COMMANDS.md
5. **Payer Resources**: See PAYER_API_GUIDE.md

---

**Last Updated**: March 11, 2026  
**Documentation Version**: 1.0  
**HAPI FHIR Version**: 8.8.0  
**Java Version**: 17  
**Spring Boot Version**: 3.5.9

---

## 📝 Version History

| Date | Changes |
|------|---------|
| 2026-03-11 | Initial documentation set created with 5 comprehensive guides |
| 2026-03-11 | Added payer/insurance resources (Organization, Coverage, Claim, EOB, Account, Invoice) |
| 2026-03-11 | Created testing and configuration guides |

---

**Ready to get started? Pick a documentation file above and dive in!** 🚀
