<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# FHIR Interoperability Platform (fhir_x12_platform)

Repository: [github.com/jorodriguezpr/fhir_x12_platform](https://github.com/jorodriguezpr/fhir_x12_platform)

## Developer notes

This project integrates multiple projects I worked on for months during 2025–2026. It is a personal project to learn and gain more experience with the HL7 FHIR standard, and with how to integrate a FHIR server with an existing HIPAA X12 / CAQH gateway that I built as another learning challenge.

You can use or modify this project to fit your needs. You can also consider hiring us to add the features you need or to make this code work for you.

## What it is

An open-source healthcare interoperability platform built on **HL7 FHIR R4**. Payers, providers and their systems use it to check **eligibility**, submit and follow **claims**, keep a **provider directory** and reconcile **payments**. It does this through three interfaces that share **one FHIR store**:

- the standard **FHIR REST API**, secured with **SMART on FHIR / OAuth 2.0**;
- a **web portal** for staff and insurance companies;
- a **HIPAA X12 gateway** that answers **270/271 eligibility** and **276/277 claim status** inside the
  **CAQH CORE Rule 2.2.0** SOAP envelope.

There is no separate eligibility database: the X12 gateway translates X12 to FHIR and back, and the answer
comes from the FHIR server's own eligibility check (`CoverageEligibilityRequest/$submit`).

## Architecture

```
 Trading partners (X12 270/276)          Staff / insurers (browser)       Other systems (FHIR apps, EHRs)
            |                                       |                                 |
            | SOAP 1.2, CAQH CORE 2.2.0             | HTTPS                           | FHIR REST + OAuth 2.0
            v                                       v                                 |
  +-------------------+                   +-------------------+                       |
  |   X12 gateway     |                   |      Portal       |                       |
  |  (Spring Boot)    |                   |    (Laravel)      |                       |
  |  :8443            |                   |  :8000            |                       |
  +---------+---------+                   +---------+---------+                       |
            |  FHIR REST (service account)          |  FHIR REST (user token)         |
            v                                       v                                 v
  +----------------------------------------------------------------------------------------------+
  |                       FHIR server (HAPI FHIR 8.8, FHIR R4)  :8080/fhir                       |
  |    payer operations: CoverageEligibilityRequest/$submit, Claim/$submit, $import-payer-data   |
  |    SMART on FHIR authorization, AuditEvent, subscriber-id search parameter                   |
  +----------------------------------------------+-----------------------------------------------+
                                                 |  JDBC
                                                 v
                                   SQL Server database HL7FHIR  (the single source of truth)

  Keycloak (:8180, realm "fhir") signs in people, apps, the gateway and trading partners.
```

## Components

| Folder | Component | Technology | Default address |
|---|---|---|---|
| [`fhir-server/`](fhir-server/) | FHIR server with the payer operations and SMART on FHIR security; the Keycloak realm and start script are in `fhir-server/keycloak/` | Java 17+ (21 recommended), HAPI FHIR 8.8 (JPA server starter), Spring Boot | http://localhost:8080/fhir |
| [`x12-gateway/`](x12-gateway/) | HIPAA X12 gateway: 270→271, 276→277, 999/TA1 for invalid X12 | Java 21, Spring Boot 3.5, Spring Web Services, HAPI FHIR client | https://localhost:8443/icgrtcore/services/Core |
| [`portal/`](portal/) | Web portal: patients, coverage, eligibility, claims, payments, providers, insurer networks | PHP 8.3, Laravel 13, Tailwind CSS | http://localhost:8000 |
| (external) | Authorization server | Keycloak 26 | http://localhost:8180/realms/fhir |

## Features

- **Eligibility**: `CoverageEligibilityRequest/$submit` tells whether a coverage is in force for a date of service,
  and returns copay, coinsurance, deductible (with the amount already used this year) and the plan's covered and
  excluded service types.
- **Claims**: `Claim/$submit` stores and adjudicates claims and pre-authorizations against the patient's coverage.
- **Payments**: `PaymentReconciliation` lines are checked against what each plan agreed to pay.
- **Insurance companies**: insurer accounts maintain patients, coverage, claims and their own provider network.
- **Administration**: one TLS certificate for all apps, installed and renewed from the portal (checked first,
  picked up without restarts, earlier certificates restorable), and the settings administrators maintain
  (addresses, HTTPS, CORS) in one shared platform folder, with passwords stored encrypted.
- **Eligibility feeds**: each insurer can keep its active members in its own SQL Server table; the platform
  synchronises it manually or on a schedule (new members added, changes applied, members who left ended).
- **X12 / CAQH CORE**: real-time 270/271 and 276/277 over SOAP 1.2 with WS-Security, as CAQH CORE Rule 2.2.0
  requires; the X12 envelope is fully validated and errors get a 999 or TA1.
- **Security**: every API call needs an OAuth 2.0 token (SMART scopes `patient/`, `user/`, `system/`). Each X12
  request is recorded as a FHIR `AuditEvent` without its payload, and no secret is stored in the source.
- **Standard FHIR**: every resource type keeps the full FHIR behaviour (search, history, transactions, `$validate`).

## Getting started

See **[INSTALL.md](INSTALL.md)** for installing the whole system: database, Keycloak, FHIR server, X12 gateway,
portal and sample data. Each component's own README describes its configuration and code in detail:

- [fhir-server/docs/PLATFORM.md](fhir-server/docs/PLATFORM.md) – platform guide: API use, insurer accounts, security
  model, the X12 ↔ FHIR mapping
- [x12-gateway/README.md](x12-gateway/README.md) – the gateway, its answer rules and the CAQH CORE test suite
- [portal/README.md](portal/README.md) – the portal

## Tests

| Component | Command | Contents |
|---|---|---|
| FHIR server | `mvn test` (in `fhir-server/`) | payer mapping and rules, eligibility with plans, SMART scopes and tokens, upstream HAPI tests |
| X12 gateway | `mvn test` (in `x12-gateway/`) | X12 reader/writer, 999/TA1, 270→271, 276→277, SOAP endpoint; every X12 output is re-read by an independent parser |
| X12 gateway | SoapUI `x12-gateway/soapui-tests/core-conformance-soapui-project.xml` | CAQH CORE conformance: envelope rules, 270/271, 276/277 (3 test cases, 30 steps, 146 assertions) |
| Portal | `php artisan test` (in `portal/`) | sign-in, pages, record management, payments |

## Test data

All sample and test data (names, addresses, member ids, NPIs, tax ids, claim numbers) is **fictitious**. The NPIs of
the X12 test data use the `19900` range with a valid check digit.

## License

Licensed under the **Apache License, Version 2.0** – see [LICENSE](LICENSE). Third-party credits and notices
(HAPI FHIR, the Laravel skeleton, CAQH CORE schema files, standards trademarks) are in [NOTICE](NOTICE).

HL7®, FHIR® and the FHIR [FLAME DESIGN]® are the registered trademarks of Health Level Seven International; their
use does not constitute endorsement by HL7. ASC X12® is a registered trademark of the Accredited Standards
Committee X12. CAQH® and CORE® are trademarks of CAQH.

## Developer

**Jose Rodriguez Arroyo** – jrpcone@gmail.com – [github.com/jorodriguezpr](https://github.com/jorodriguezpr) –
[microrepair.net](https://microrepair.net)
