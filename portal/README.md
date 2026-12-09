<!--
  Based on the Laravel application skeleton (MIT, Copyright (c) Taylor Otwell).
  Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net; changes under Apache-2.0
  SPDX-License-Identifier: Apache-2.0 AND MIT
-->
# FHIR Platform Portal

The web portal of the FHIR interoperability platform: a standard Laravel application for provider and payer
staff, and for patients, on top of an HL7 FHIR R4 server.

- **Eligibility**: check whether a patient's coverage is in force for a date of service, and their costs
  (`CoverageEligibilityRequest/$submit`).
- **Claims**: submit claims and pre-authorizations and see how the plan adjudicated them (`Claim/$submit`).
- **Payments**: record payments received from medical plans (`PaymentReconciliation`) and see whether each one
  matches what the plan agreed to pay.
- **Directory**: practitioners, facilities and medical plans.
- **Patients**: search patients, see their coverage, claims and eligibility checks. Patients who sign in see only
  their own records.

The portal stores no medical data. It talks to the FHIR server only through the standard FHIR REST API, with
the signed-in person's own access token, so the FHIR server decides what each person may see or do.

## Sign-in

SMART on FHIR / OpenID Connect against the platform's Keycloak realm `fhir`, client `fhir-portal`:
authorization code flow with PKCE (S256), `state` and `nonce` checked, tokens kept in the server-side session
and refreshed shortly before they expire.

| Role in Keycloak | In the portal |
|---|---|
| `fhir-admin` | everything, plus Administration (load the payer database) |
| `fhir-user` | provider / payer staff: patients, eligibility, claims, payments, directory |
| user attribute `patient` = a Patient id | patient: their own coverage, claims and eligibility checks |

## Requirements

PHP 8.3+ (extensions: openssl, pdo_sqlite, mbstring, curl, fileinfo), Composer, Node 20+, and the platform's
FHIR server and Keycloak running (see the platform's `docs/PLATFORM.md`).

## Setup

```bash
composer install
cp .env.example .env
php artisan key:generate
php artisan migrate            # sessions and cache tables (SQLite by default)
npm install && npm run build
php artisan serve              # http://localhost:8000
```

In `.env`:

```dotenv
FHIR_BASE_URL=http://localhost:8080/fhir
OIDC_ISSUER=http://localhost:8180/realms/fhir
OIDC_CLIENT_ID=fhir-portal
OIDC_CLIENT_SECRET=            # the fhir-portal client secret from Keycloak
OIDC_REDIRECT_URI=http://localhost:8000/auth/callback
```

The redirect URI must also be listed on the `fhir-portal` client in Keycloak.

## Code map

| Path | What it is |
|---|---|
| `app/Services/OidcClient.php` | sign-in: discovery, PKCE login URL, code exchange, refresh, logout |
| `app/Services/FhirClient.php` | FHIR REST client (read, search, create, `$submit`, server operations) |
| `app/Http/Middleware/EnsureSignedIn.php` | `signed.in`, `signed.in:staff`, `signed.in:admin`; refreshes tokens |
| `app/Support/PaymentValidator.php` | checks a PaymentReconciliation against the ClaimResponses it pays |
| `app/Support/Fhir.php` | readable text for FHIR elements (names, codes, money, periods) |
| `app/Http/Controllers/*` | one controller per area (patients, eligibility, claims, payments, directory, admin) |
| `resources/views/*` | Blade views (Tailwind CSS) |

## Tests

```bash
php artisan test
```

The tests fake the FHIR server and Keycloak (`Http::fake`), so they need neither.

## License

Apache License 2.0. See [LICENSE](LICENSE).
