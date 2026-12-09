<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# HIPAA X12 gateway (CAQH CORE Rule 2.2.0)

A SOAP 1.2 endpoint for trading partners that speak HIPAA X12 inside the CAQH CORE real-time envelope.
It keeps **no data of its own**: each request is translated to FHIR, answered by the platform's FHIR server,
and translated back to X12.

| Request | FHIR used | Response |
|---|---|---|
| 270 eligibility (005010X279A1) | `Organization` (payer), `Coverage?subscriber-id=` / `identifier=`, `Patient`, `CoverageEligibilityRequest/$submit` | 271 |
| 276 claim status (005010X212) | `Practitioner`/`Organization` by NPI, `Coverage`, `Patient`, `Claim` + `ClaimResponse` (`_revinclude`) | 277 |
| Invalid X12 | – | 999 (005010X231A1) or TA1 |

Endpoint: `https://localhost:8443/icgrtcore/services/Core` (WSDL: `.../Core/Core.wsdl`).
Every request is recorded as a FHIR `AuditEvent` (partner, transaction type, PayloadID, outcome, patients
concerned; never the payload). The gateway's log never contains X12 data.

## Run it

Needs the platform running: FHIR server (:8080) and Keycloak (:8180, started with `start-keycloak.ps1`,
which creates the `x12-gateway` client secret and the test partner password in its `local-secrets.json`).

```powershell
cd hipaa
powershell -ExecutionPolicy Bypass -File scripts\setup-dev.ps1   # once: TLS keystore + config/secrets.yml (git-ignored)
mvn spring-boot:run
```

Configuration is in `src/main/resources/application.yml`; secrets only in `config/secrets.yml` or environment
variables (`GATEWAY_OAUTH_CLIENT_SECRET`, `SERVER_SSL_KEY_STORE_PASSWORD`, ...).

## Trading partners

Partners are Keycloak users of the platform realm with the realm role **`x12-partner`**. The gateway checks
the WS-Security `UsernameToken` (PasswordText, as CORE requires) with a Keycloak direct grant on its own
client and remembers a successful sign-in for 5 minutes. A wrong or missing token gets the CORE fault
(`Sender` / `wsse:FailedAuthentication`, "The security token could not be authenticated or authorized").
The gateway itself calls FHIR with the service account of `x12-gateway` (role `fhir-system`).

## How it answers

**271** – the payer is found by the NM109 of 2100A (any of its identifiers); the member by member id
(`Coverage.subscriberId`, or a member's own id in `Coverage.identifier` type MB – a dependent with an own id is
returned as the subscriber). Demographic rejects (2100C AAA): 72 id missing/unknown; 73 last name missing or
different (or first name different); 71 date of birth different; 58 neither first name nor date of birth sent.
Benefits come from `$submit`: EB*1 active (EB06 = item term), EB*I not covered, EB*6 inactive, EB*C deductible
(23 calendar year, 29 remaining = allowed − used), EB*B copay, EB*A coinsurance, then DTP*348 benefit begin.
The provider's TRN comes back as TRN*2, REF*EJ is echoed.

**277** – unknown provider NPI: STC E0:24:1P; subscriber / dependent not found: D0:26:IL / D0:26:03. Claims
are searched among the provider's claims for that member and payer and must match every key sent (REF*1K payer
claim number, REF*D9, REF*EJ, REF*BLT, AMT*T3, SVC + REF*FJ; DTP*472 when no claim id was sent). Not found:
D0:599 (claim id sent), D0:32 (group number differs), D0:35 (otherwise). STC values come from the
ClaimResponse's `x12-claim-status` extension (or its outcome), amounts from Claim/ClaimResponse, the check
number and date from `ClaimResponse.payment`.

X12 ↔ FHIR conventions (identifier systems, extensions): see the platform's `docs/PLATFORM.md`, section
"X12 gateway", and `fhir/X12Fhir.java`.

## Code

| Package | Role |
|---|---|
| `x12` | reader (envelope checks: ISA/IEA, GS/GE, ST/SE counts and control numbers), writer (fixed-width ISA, segment counts, delimiter-safe data), HL tree, 999/TA1 |
| `eligibility` | 270 parser (implementation checks → 999), FHIR lookups, 271 writer |
| `claims` | 276 parser, claim matching, 277 writer |
| `fhir` | `PayerData` (all FHIR access), HAPI client implementation, Keycloak tokens |
| `soap` | CORE endpoint, partner authentication, `soapenv` prefix, audit |

## Tests

* `mvn test` – 27 tests: X12 reader/writer/999, 270→271 and 276→277 with in-memory payer data, the SOAP
  endpoint in Spring. Every interchange the gateway writes is re-read with the independent StAEDI parser.
* CAQH CORE suite (SoapUI, `soapui/caqh-core-soapui-project.xml`) against the running gateway with the
  CAQH test data loaded:

  ```powershell
  python tools\load_caqh_test_data.py          # idempotent; tagged urn:fhir-portal:dataset|caqh-test
  # --replace first removes an earlier copy of the data set (use it after keys or identifiers changed)
  $s = Get-Content <platform>\keycloak\local-secrets.json -Raw | ConvertFrom-Json
  & '<SoapUI>\bin\testrunner.bat' -r -a -j -fsoapui\results "-PpartnerPassword=$($s.x12PartnerPassword)" soapui\caqh-core-soapui-project.xml
  ```

  Result 2026-12-08: 3 test cases, 51 steps, 295 assertions, 0 failed.

### Test data

`tools/caqh-test-data.json` holds the whole data set: payers, providers by NPI, the benefit plan, members with
their coverage, claims and claim statuses. **All names and identifiers are fictitious** (NPIs use the 19900
range with a valid check digit; member ids start with 7; tax ids are 99000000x). FHIR keeps names in natural
casing (`Rivera, Elena`); the gateway writes X12 text in upper case without accents (the X12 basic character
set), so the suite's requests and assertions use upper case.

### Changes made to the SoapUI suite (requests only; no assertion was changed)

* Neutral payer name and id (`SAMPLE PAYER`, `990000001`) and suite names; endpoint `https://localhost:8443`;
  the partner password is the project property `partnerPassword` instead of a fixed value; the old servers'
  endpoints were removed.
* 270 `RTTxRejectedWith999`: the request was a valid 270; its 2100A NM1 is now missing (→ 999 IK3 NM1 … 3).
* 270 success cases (3): the requests now send the TRN and REF*EJ the assertions expect back, and ask about the
  person the assertions expect (the dependents of policy 70000000117; the "no coverage" case asks for service
  type 20, which the plan does not cover).
* 276 `ByPatientCtrlNum` and `ByOnlyClmSrvDt`: the requests now search for the claim the assertions expect
  (the second one also had an IEA control number that did not match its ISA).
* 270 `RTTxSuccessSub271SubSpecificSrvType`: its closing tag was misspelled (invalid XML).
* All person, provider and payer names and all member ids, NPIs and tax ids were replaced by fictitious ones,
  in the requests and, identically, in the assertions that echo them.

## History

Version 1 (until 2026-12) kept its own SQL Server database and wrote X12 by hand.
Version 2 has no database: eligibility and claim status come from the platform's FHIR store.
