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

## Screenshots

All data shown is fictitious sample data. Click an image for the full size.

### Sign-in (SMART on FHIR / OpenID Connect)

<table>
<tr><td width="50%"><a href="docs/screenshots/01-sign-in.png"><img src="docs/screenshots/01-sign-in.png" alt="Portal sign-in page"></a><br><sub>Portal sign-in page</sub></td><td width="50%"><a href="docs/screenshots/02-keycloak-sign-in.png"><img src="docs/screenshots/02-keycloak-sign-in.png" alt="Keycloak sign-in (OAuth 2.0 / OpenID Connect)"></a><br><sub>Keycloak sign-in (OAuth 2.0 / OpenID Connect)</sub></td></tr>
</table>

### Staff: patients, eligibility, claims, payments

<table>
<tr><td width="50%"><a href="docs/screenshots/03-dashboard.png"><img src="docs/screenshots/03-dashboard.png" alt="Dashboard: patients, coverage, claims, eligibility checks and payments"></a><br><sub>Dashboard: patients, coverage, claims, eligibility checks and payments</sub></td><td width="50%"><a href="docs/screenshots/04-patients.png"><img src="docs/screenshots/04-patients.png" alt="Patients: search by name, member ID, record or contract number"></a><br><sub>Patients: search by name, member ID, record or contract number</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/05-patient.png"><img src="docs/screenshots/05-patient.png" alt="Patient: coverage in force, claims and eligibility history"></a><br><sub>Patient: coverage in force, claims and eligibility history</sub></td><td width="50%"><a href="docs/screenshots/06-eligibility-check.png"><img src="docs/screenshots/06-eligibility-check.png" alt="Eligibility check: CoverageEligibilityRequest/$submit"></a><br><sub>Eligibility check: CoverageEligibilityRequest/$submit</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/07-eligibility-result.png"><img src="docs/screenshots/07-eligibility-result.png" alt="Eligibility result: coverage, plan and benefits"></a><br><sub>Eligibility result: coverage, plan and benefits</sub></td><td width="50%"><a href="docs/screenshots/09-claims.png"><img src="docs/screenshots/09-claims.png" alt="Claims and pre-authorizations with their adjudication"></a><br><sub>Claims and pre-authorizations with their adjudication</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/10-claim.png"><img src="docs/screenshots/10-claim.png" alt="Claim: services billed and adjudication (what the plan pays)"></a><br><sub>Claim: services billed and adjudication (what the plan pays)</sub></td><td width="50%"><a href="docs/screenshots/11-new-claim.png"><img src="docs/screenshots/11-new-claim.png" alt="New claim: Claim/$submit to the plan"></a><br><sub>New claim: Claim/$submit to the plan</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/12-new-payment.png"><img src="docs/screenshots/12-new-payment.png" alt="Recording a payment from a plan"></a><br><sub>Recording a payment from a plan</sub></td><td width="50%"><a href="docs/screenshots/12-payment.png"><img src="docs/screenshots/12-payment.png" alt="Payment check: paid amounts against the adjudicated amounts"></a><br><sub>Payment check: paid amounts against the adjudicated amounts</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/14-providers.png"><img src="docs/screenshots/14-providers.png" alt="Provider directory (practitioners with NPI)"></a><br><sub>Provider directory (practitioners with NPI)</sub></td><td width="50%"><a href="docs/screenshots/15-organizations.png"><img src="docs/screenshots/15-organizations.png" alt="Organizations: insurance companies and facilities"></a><br><sub>Organizations: insurance companies and facilities</sub></td></tr>
</table>

### Insurance company staff and patients

<table>
<tr><td width="50%"><a href="docs/screenshots/23-insurer-view.png"><img src="docs/screenshots/23-insurer-view.png" alt="Insurance company staff (role fhir-insurer)"></a><br><sub>Insurance company staff (role fhir-insurer)</sub></td><td width="50%"><a href="docs/screenshots/24-patient-view.png"><img src="docs/screenshots/24-patient-view.png" alt="Patient view: own coverage and claims only (SMART patient scopes)"></a><br><sub>Patient view: own coverage and claims only (SMART patient scopes)</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/16-organization.png"><img src="docs/screenshots/16-organization.png" alt="Insurance company with its provider network"></a><br><sub>Insurance company with its provider network</sub></td><td width="50%"><a href="docs/screenshots/25-about.png"><img src="docs/screenshots/25-about.png" alt="About: version, developer, components and credits"></a><br><sub>About: version, developer, components and credits</sub></td></tr>
</table>

### Administration

<table>
<tr><td width="50%"><a href="docs/screenshots/17-admin-overview.png"><img src="docs/screenshots/17-admin-overview.png" alt="Overview: payer database import and eligibility feeds (schedules, runs)"></a><br><sub>Overview: payer database import and eligibility feeds (schedules, runs)</sub></td><td width="50%"><a href="docs/screenshots/18-admin-certificate.png"><img src="docs/screenshots/18-admin-certificate.png" alt="Certificate: one TLS certificate for all apps, checked and replaced without restarts"></a><br><sub>Certificate: one TLS certificate for all apps, checked and replaced without restarts</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/19-admin-settings.png"><img src="docs/screenshots/19-admin-settings.png" alt="Settings: public and internal addresses, HTTPS, CORS, apps and change log"></a><br><sub>Settings: public and internal addresses, HTTPS, CORS, apps and change log</sub></td><td width="50%"><a href="docs/screenshots/20-admin-feed-source.png"><img src="docs/screenshots/20-admin-feed-source.png" alt="Feed source: an insurer's eligibility table"></a><br><sub>Feed source: an insurer's eligibility table</sub></td></tr>
<tr><td width="50%"><a href="docs/screenshots/21-admin-x12-partners.png"><img src="docs/screenshots/21-admin-x12-partners.png" alt="X12 trading partners (CAQH CORE accounts)"></a><br><sub>X12 trading partners (CAQH CORE accounts)</sub></td><td width="50%"><a href="docs/screenshots/22-admin-connections.png"><img src="docs/screenshots/22-admin-connections.png" alt="Connections: databases and client secret rotation"></a><br><sub>Connections: databases and client secret rotation</sub></td></tr>
</table>

<p align="center"><a href="docs/screenshots/26-dashboard-dark.png"><img src="docs/screenshots/26-dashboard-dark.png" alt="Dark mode" width="70%"></a><br><sub>Dark mode</sub></p>

## X12 in action

A real exchange with the gateway (CAQH CORE envelope, SOAP 1.2), with the fictitious member Elena Rivera of the
CAQH test data. The 270 asks whether she is covered today (service type 30); the 271 is built from the FHIR
store: the coverage in force (`EB*1`), the plan's group (`REF*6P`) and its cost sharing (`EB*C` deductibles), with
names in the X12 basic character set.

```text
270 (request)                                             271 (response)
ST*270*0001*005010X279A1~                                 ST*271*0001*005010X279A1~
BHT*0022*13*CORE270-1*20261209*0124~                      BHT*0022*11*CORE270-1*20261209*0124~
HL*1**20*1~                                               HL*1**20*1~
NM1*PR*2*SAMPLE PAYER*****PI*990000001~                   NM1*PR*2*SAMPLE PAYER*****PI*990000001~
HL*2*1*21*1~                                              HL*2*1*21*1~
NM1*1P*2*NORTHSIDE COMMUNITY HOSPITAL*****XX*1990000022~  NM1*1P*2*NORTHSIDE COMMUNITY HOSPITAL*****XX*1990000022~
HL*3*2*22*0~                                              HL*3*2*22*0~
TRN*1*CORE270-1*91990000022~                              TRN*2*CORE270-1*91990000022~
NM1*IL*1*RIVERA*ELENA****MI*70000000117~                  NM1*IL*1*RIVERA*ELENA****MI*70000000117~
DMG*D8*19830817~                                          REF*6P*EOPR24~
DTP*291*D8*20261209~                                      N3*100 CALLE EJEMPLO~
EQ*30~                                                    N4*SAN JUAN*PR*00901~
SE*13*0001~                                               DMG*D8*19830817*F~
                                                          EB*1*IND*30*********W~
                                                          EB*C*IND*30***23*0*****W~
                                                          EB*C*IND*30***29*0*****W~
                                                          EB*1*IND*AI***25******W~
                                                          DTP*348*D8*20110101~
                                                          SE*19*0001~
```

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
