<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# FHIR Interoperability Platform

An open-source healthcare interoperability platform on HL7 FHIR R4. Other systems (provider EHRs, payer
systems, apps) exchange data with it through the standard FHIR REST API; people use it through a web portal.

What it is for:

- **Eligibility**: is a patient's coverage in force for a date of service, and what does the patient pay?
- **Claims**: submit claims and pre-authorizations, get them adjudicated against the patient's coverage.
- **Providers**: a directory of practitioners, facilities and medical plans.
- **Payments**: record payments received from medical plans and check them against what each plan agreed to pay.

## Parts

| Part | What it is | Default address |
|---|---|---|
| FHIR server | HAPI FHIR 8.8 (this project), FHIR R4, data in SQL Server (database `HL7FHIR`) | http://localhost:8080/fhir |
| Authorization server | Keycloak 26, realm `fhir` (SMART on FHIR / OAuth 2.0 / OpenID Connect) | http://localhost:8180/realms/fhir |
| Portal | Laravel web app (separate project `fhir-portal`), talks to the FHIR server only through the FHIR API | http://localhost:8000 |
| Payer database | SQL Server database `Elegibility`: the original payer tables, loaded into the FHIR store on request | — |
| X12 gateway | CAQH CORE Rule 2.2.0 SOAP endpoint (separate project `hipaa-eligibility-service`): X12 270/276 in, 271/277 out, answered from the FHIR store | https://localhost:8443/icgrtcore/services/Core |

The FHIR store is the **single source of truth**. Every resource type has the full standard FHIR behaviour
(read, search, create, update, delete, history, transactions, `$validate`).

## Running it (no Docker)

Requirements: Java 17+ (21 recommended), Maven 3.9, SQL Server, PHP 8.3 with Composer, Node 20+.

1. **SQL Server**: start the service and make sure the `HL7FHIR` database exists (HAPI creates its tables on
   first start). For the payer data, `Elegibility` is built with `sql/create_elegibility_database.sql`,
   `sql/create_payor_tables_elegibility.sql`, `sql/create_fhir_resource_tables_elegibility.sql`, then the sample
   data `sql/seed_elegibility_sample.sql`.

2. **Keycloak**: unpack the Keycloak zip (https://www.keycloak.org/downloads), then

   ```powershell
   keycloak\start-keycloak.ps1 -KeycloakHome C:\tools\keycloak-26.3.3 -AdminUser kcadmin -AdminPassword '<choose one>' -DemoUsers
   ```

   The first start imports the realm (`keycloak/fhir-realm.json`) and, with `-DemoUsers`, four demo accounts
   (`admin.demo`, `staff.demo`, `insurer.demo` for Bayshore Health Plan `INS-BHP-001`, `patient.demo`). The realm files hold no secrets: the client secrets and the
   demo password are `${FHIR_...}` placeholders. On its first run the script generates random values into
   `keycloak/local-secrets.json` (git-ignored) and passes them to Keycloak for the import. Put
   `portalClientSecret` from that file into the portal's `OIDC_CLIENT_SECRET`; `demoPassword` is the demo
   accounts' password. Demo users are for development only: do not import them anywhere else.

3. **FHIR server**: copy `config/secrets.example.yaml` to `config/secrets.yaml` and fill in the database logins
   (or use the environment variables listed in that file), then from the project folder

   ```powershell
   mvn -Pboot spring-boot:run
   ```

   Passwords are never stored in `application.yaml` (it is packed into the WAR). `config/secrets.yaml` is read
   from the working directory and is ignored by git.

4. **Load the payer data** (once, and again whenever the payer database gets new records): sign in to the portal
   as an administrator → Administration → *Run import*, or call `POST /fhir/$import-payer-data` with an admin
   token. The import only **adds** records that are not in the FHIR store yet; records already there are left
   exactly as they are, because from then on they are maintained in the portal (or through the API).

5. **Portal**: see the portal's README (`composer install`, `npm install && npm run build`, `.env`, `php artisan serve`).

## Insurance companies

Staff of an insurance company sign in to the portal with the Keycloak role **`fhir-insurer`** (it includes
`fhir-user`). They see all data, like other staff, and can also maintain it:

| Records | Add | Edit | Enable / disable | Delete |
|---|---|---|---|---|
| Patients | yes | yes | `active` | only when nothing uses it |
| Coverage (policies, copay, copay %) | yes | yes | `status` active / cancelled | only when nothing uses it |
| Claims | yes (submit) | *Correct claim*: a new claim with `related.relationship = prior`, the original is cancelled | `status` | with its ClaimResponse, when no payment uses it |
| Eligibility checks, payments | yes | — | `status` | eligibility check = request + answer |
| Providers and facilities (shared by all insurers) | yes, and it joins their network | only the insurer that added it (`meta.tag urn:fhir-portal:created-by`) or an administrator | same rule | same rule, network entries go with it |
| Their provider network | add / remove | — | each entry | yes |

"Delete" is offered only when no other record references the record (the FHIR server enforces the same rule);
otherwise the portal says what uses it and offers *Disable*. Disabled coverage is not in force; cancelled claims
are not waiting for payment; cancelled payments do not count as paid; disabled providers cannot be chosen on a
new claim. A deleted record that came from the payer database would be added again by the next payer import.

**Patient numbers:** the patient form has a **Record number** and a **Contract number** (contractNo). They are
stored as Patient identifiers with the systems `urn:fhir-portal:patient` and `urn:fhir-portal:contract`, and
other identifiers (such as `urn:payerdb:patient`) are kept. Neither has to be unique: family members can
share a contract number.

**Searching eligibility checks:** the portal's Eligibility page searches by patient name, member ID
(subscriber ID), contract number or record number, or by all four at once. It first finds the patients, then
their checks:

```
GET [base]/Patient?name=Smith                                            (any part of the name)
GET [base]/Patient?identifier=urn:fhir-portal:contract|CT-10045          (contract number)
GET [base]/Patient?identifier=urn:fhir-portal:patient|MRN-77             (record number)
GET [base]/Coverage?subscriber-id=BCX111222333                           (member ID -> Coverage.beneficiary)
GET [base]/CoverageEligibilityResponse?patient=Patient/1052,Patient/1053
```

FHIR R4 has no search parameter for the member ID (`Coverage.subscriberId`). This server adds one, the
`SearchParameter/coverage-subscriber-id` resource (code `subscriber-id`, token, exact match). It is created at
startup when it is missing or has changed (`PayerSearchParameters`). After it is created or changed, the
existing coverages are re-indexed in the background, which takes a minute or two. Coverage saved later is
indexed right away. The parameter is listed in `GET [base]/metadata` like the standard ones.

A provider network entry is a standard **PractitionerRole** (doctor) or **OrganizationAffiliation** (facility)
with `organization` = the insurer and code `urn:fhir-portal:role|network-provider`.

**Linking an insurer account:** in the Keycloak console, realm `fhir` → Users → the user → *Role mapping*: assign
`fhir-insurer`; *Details*: set **Insurance company (FHIR Organization)** (user attribute `insurer`) to either
`Organization/<id>` or an identifier `system|value`, e.g. `urn:payerdb:organization|INS-BHP-001`. It reaches the
portal as the `insurer` claim of the access token. Insurance companies themselves are added by administrators.

## Using the API from another system

Every request needs an OAuth 2.0 bearer token, except `GET /fhir/metadata` and
`GET /fhir/.well-known/smart-configuration` (which tell clients where to get tokens).

**Backend system** (client credentials, scopes `system/...`): the client needs the `fhir-system` role.

```bash
TOKEN=$(curl -s -X POST http://localhost:8180/realms/fhir/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=fhir-system -d client_secret=... \
  -d "scope=system/*.cruds" | jq -r .access_token)

curl -H "Authorization: Bearer $TOKEN" "http://localhost:8080/fhir/Coverage?beneficiary=Patient/1052"
```

**Apps acting for a person** (authorization code + PKCE): staff need the `fhir-user` role for `user/...`
scopes; patients get `patient/...` scopes for their own record (the `patient` claim comes from the user's
`patient` attribute in Keycloak).

### Eligibility: `POST [base]/CoverageEligibilityRequest/$submit`

Input: a `Parameters` resource whose `resource` part is the CoverageEligibilityRequest. The server stores the
request, checks the patient's coverage (the ones named in `insurance`, or else all of the patient's coverage
with that insurer) and returns the stored **CoverageEligibilityResponse**:

- `insurance[].inforce`: the coverage is `active`, the patient is its beneficiary, the insurer is its payor and
  the date of service (`servicedDate`, or today) is inside its period;
- `insurance[].item[].benefit`: copay / coinsurance / deductible from the coverage's `costToBeneficiary`;
- `disposition` and `error[]` explain a "not eligible" answer.

### Claims: `POST [base]/Claim/$submit`

The operation defined by FHIR R4 core. Input: `Parameters` with `resource` = the Claim (or a Bundle whose
first entry is the Claim). The server checks the references, stores the Claim, adjudicates it against its focal
coverage and returns the stored **ClaimResponse**:

- coverage not in force → `outcome = error` with the reasons in `error[]`, no payment;
- otherwise each item gets `submitted`, `eligible`, `copay`, `benefit` adjudications; the coverage's fixed copay
  is charged once and its copay percentage (`copaypct`) on the rest; `use = claim` gets a `payment` of the benefit
  total, a pre-authorization gets a `preAuthRef`.

These are deliberately simple, visible rules (`ca.uhn.fhir.jpa.starter.payer.ClaimAdjudicator`): deductibles,
fee schedules and medical policy are where a real payer plugs in its own rules.

### Payments

Payments from medical plans are standard **PaymentReconciliation** resources, one `detail` per paid claim
(`detail.response` = the ClaimResponse). The portal's Payments page checks each line against the ClaimResponse
(`payment.amount`, or its `benefit` total): matches, under- or overpaid, paid by a different plan, or a total that
is not the sum of its lines.

### Loading the payer database: `POST [base]/$import-payer-data` (admin only)

Reads the `Elegibility` database and writes everything into the FHIR store in **one FHIR transaction** of
conditional creates (`POST Patient` with `If-None-Exist: identifier=urn:payerdb:patient|1051`), so it can run any
number of times: missing records are added, records already in the FHIR store are left as they are (they are
maintained in the portal from then on), nothing is duplicated. Every imported resource keeps its payer-database key
as an identifier with system `urn:payerdb:<kind>`.

### Eligibility feeds: `$eligibility-feed-status`, `$eligibility-feed-run`, `$eligibility-feed-schedule` (admin only)

For insurers that keep their active eligibility in their own SQL Server table: each insurer is a source that is
synchronised manually or on a schedule (Administration → Eligibility feeds). New members are added, changed data is
updated (the insurer's table wins), members who left the table get their coverage ended, with a safety limit.
See [ELIGIBILITY-FEED.md](ELIGIBILITY-FEED.md).

## X12 gateway (CAQH CORE)

The gateway (project `hipaa-eligibility-service`, see its README) translates HIPAA X12 to FHIR and back and keeps
no data of its own. Its CAQH test data set (fictitious) is loaded by `tools/load_caqh_test_data.py` (resources
tagged `urn:fhir-portal:dataset|caqh-test`). Names are stored in natural casing; the gateway writes X12 text in
upper case without accents (the X12 basic character set).

* **Accounts** (Keycloak realm `fhir`): client `x12-gateway` – its service account (role `fhir-system`) calls
  the FHIR server; its direct grant only checks trading partners, who are users with the role `x12-partner`.
  Secrets: `x12GatewayClientSecret` and the test partner's `x12PartnerPassword` in `keycloak/local-secrets.json`.
* **Audit**: one `AuditEvent` per request (partner, payload type, CORE PayloadID, outcome, patients concerned).
* **Search parameter** `Coverage?subscriber-id=` (see "Patient numbers" above) finds members by the id on the card.

How X12 data is kept in FHIR:

| X12 | FHIR |
|---|---|
| NM108/09 PI payer id, FI tax id, 46 ETIN, XX NPI | `Organization.identifier` / `Practitioner.identifier`: `urn:fhir-portal:payer-id`, `urn:oid:2.16.840.1.113883.4.4`, `urn:fhir-portal:etin`, `http://hl7.org/fhir/sid/us-npi` |
| policy / subscriber id (NM109 MI) | `Coverage.subscriberId` |
| a member's own id (dependent with a unique id) | `Coverage.identifier` system `urn:fhir-portal:member-id`, type MB |
| group number (REF*6P) | `Coverage.class` type `group` |
| plan benefits, service types (EB03), time period (EB06) | `Coverage.class` type `plan` → `InsurancePlan.identifier`; `InsurancePlan.coverage.benefit.type` (`https://x12.org/codes/service-type-codes`), `.limit.code` (`https://x12.org/codes/time-period-qualifiers`) |
| deductible, remaining deductible (EB*C 23 / 29) | `Coverage.costToBeneficiary` type `deductible`; the eligibility answer adds `benefit.usedMoney` (deductible adjudications of the year) |
| patient control number (REF*EJ), clearinghouse trace (REF*D9) | `Claim.identifier` `urn:fhir-portal:patient-control-number`, `urn:fhir-portal:clearinghouse-trace` |
| bill type (REF*BLT) | `Claim.supportingInfo` category `typeofbill` (`http://hl7.org/fhir/us/carin-bb/CodeSystem/C4BBSupportingInfoType`), code in `https://www.nubc.org/CodeSystem/TypeOfBill` |
| line item control number (REF*FJ) | `Claim.item` extension `urn:fhir-portal:StructureDefinition/line-item-control-number` (valueString) |
| SVC01 HC / NU codes and modifiers | `Claim.item.productOrService` / `.modifier`: `http://www.ama-assn.org/go/cpt`, `https://www.nubc.org/CodeSystem/RevenueCodes` |
| payer claim control number (REF*1K) | `ClaimResponse.identifier` `urn:fhir-portal:payer-claim-control-number` |
| claim / line status (STC01 category:status:entity) | extension `urn:fhir-portal:StructureDefinition/x12-claim-status` on `ClaimResponse` / `ClaimResponse.item` (sub-extensions `category`, `status`, `entity`, valueCoding in `https://x12.org/codes/claim-status-category-codes`, `.../claim-status-codes`, `.../entity-identifier-codes`); without it the status follows `ClaimResponse.outcome` |
| status date, paid amount, check date and number (STC02/06, 05, 08, 09) | `ClaimResponse.created`, `.payment.amount` (or total `benefit`), `.payment.date`, `.payment.identifier` |

**Eligibility answers with a plan**: when a coverage names an `InsurancePlan`, `CoverageEligibilityRequest/$submit`
answers per requested category: category 30 gets the costs plus one item per other benefit type of the plan;
any other category is covered when the plan lists it and `excluded` when it does not.

## Security model

| Token | Can do |
|---|---|
| none | `GET /metadata`, `GET /.well-known/smart-configuration` |
| `patient/*.rs` + `patient` claim | read that patient's compartment (their coverage, claims, eligibility) and the provider/plan directory (Organization, Practitioner, Location, ...) |
| `user/*.read` + role `fhir-user` | read everything |
| `user/*.cruds` + role `fhir-user` | read and write, `Claim/$submit`, `CoverageEligibilityRequest/$submit` |
| `user/*.cruds` + role `fhir-insurer` | the same on the API (the role includes `fhir-user`); the portal also shows them the add / edit / disable / delete pages |
| `system/*...` + role `fhir-system` | the same for backend systems |
| role `x12-partner` (no FHIR access) | trading partner of the X12 gateway; only signs in to the gateway (WS-Security UsernameToken) |
| role `fhir-admin` | everything, including `$import-payer-data` and the eligibility feed operations |

Tokens are checked for signature (the issuer's published keys), issuer, expiry and audience (`fhir-server`).
The MCP endpoint (`/mcp/*`) and CDS Hooks (`/cds-services/*`) need a token too. Settings: `smart.*` in
`application.yaml` (`smart.enabled=false` turns all of this off, for local development only).

For production: run Keycloak with `kc.bat start` on a real database and HTTPS, set `smart.issuer` to its public
address, regenerate the client secrets, enable `encrypt=true` on the SQL Server connections, and restrict CORS
(`hapi.fhir.cors.allowed_origin`) to the portal's address.

## Tests

```powershell
mvn test                                   # unit tests (payer mapping and rules, SMART scopes and tokens)
$env:PAYER_TEST_DB_URL = 'jdbc:sqlserver://...;databaseName=Elegibility;...'
$env:PAYER_TEST_DB_USERNAME = '...'; $env:PAYER_TEST_DB_PASSWORD = '...'
mvn test -Dtest=PayerImportLiveTest       # maps every payer-database row and validates it against FHIR R4
```

## Payer sample data

`sql/seed_elegibility_sample.sql` fills the payer database with one consistent, fictitious sample set: six
insurers (Summit Ridge Health Insurance, Bayshore Health Plan, Crestline Health Assurance, Brightline Dental Plan,
Riverbend Health Partners, Clearpoint Vision Plan), five facilities, five practitioners, nine patients in two
families (Navarro, Collins) plus two individual patients, 16 coverages, five claims and pre-authorizations with
their responses, and one eligibility check. Every row passes the referential checks at the end of the script and
maps to valid FHIR R4 (`PayerImportLiveTest`). Running the script again replaces the rows.
