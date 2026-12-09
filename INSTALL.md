<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# Installing the FHIR Interoperability Platform

This guide installs the whole system on one machine for development and evaluation: database, Keycloak,
FHIR server, X12 gateway, portal and sample data. Section 11 lists what to change for production.

The helper scripts are PowerShell scripts for **Windows 10/11 or Windows Server**. The components themselves
(Java, PHP, Keycloak, SQL Server) also run on Linux; there, run the commands that the scripts run.

## 1. What gets installed

| Component | Folder | Port | Started with |
|---|---|---|---|
| SQL Server database `HL7FHIR` | – | 1433 | SQL Server service |
| Keycloak (realm `fhir`) | `fhir-server/keycloak/` | 8180 | `start-keycloak.ps1` |
| FHIR server | `fhir-server/` | 8080 | `mvn -Pboot spring-boot:run` |
| X12 gateway (CAQH CORE) | `x12-gateway/` | 8443 (HTTPS) | `mvn spring-boot:run` |
| Portal | `portal/` | 8000 | `php artisan serve` |

Start them in this order: database → Keycloak → FHIR server → X12 gateway and portal.

## 2. Requirements

| Software | Version | Used by |
|---|---|---|
| JDK (e.g. Eclipse Temurin) | 21 | FHIR server, X12 gateway, `keytool` |
| Apache Maven | 3.9 or later | FHIR server, X12 gateway |
| Microsoft SQL Server (Express or Developer is enough) | 2019 or later, TCP/IP enabled on port 1433, SQL Server authentication enabled | FHIR store |
| Keycloak | 26.3 (the zip distribution) | sign-in for all parts |
| PHP | 8.3 or later, extensions `openssl`, `pdo_sqlite`, `mbstring`, `curl`, `fileinfo` | portal |
| Composer | 2 | portal |
| Node.js | 20.19 or later (or 22.12 or later) | portal (building the CSS/JS) |
| Python | 3.10 or later | loading the X12 test data |
| SoapUI (open source) | 5.9 (optional) | running the CAQH CORE conformance tests |

Check them:

```powershell
java -version; mvn -version; php -v; composer --version; node -v; python --version
```

## 3. Get the code

```powershell
git clone https://github.com/jorodriguezpr/fhir_x12_platform.git
cd fhir_x12_platform
```

In the rest of this guide, `<repo>` is this folder.

## 4. Database

Create the FHIR database and a login for the server (in SQL Server Management Studio or `sqlcmd`, as an
administrator). Choose your own password:

```sql
CREATE DATABASE HL7FHIR;
GO
CREATE LOGIN fhir_app WITH PASSWORD = '<choose a strong password>';
GO
USE HL7FHIR;
CREATE USER fhir_app FOR LOGIN fhir_app;
ALTER ROLE db_owner ADD MEMBER fhir_app;   -- the server creates and updates its own tables
GO
```

The FHIR server creates its tables on the first start.

## 5. Keycloak

1. Download the Keycloak zip from https://www.keycloak.org/downloads and unpack it, for example to
   `C:\tools\keycloak-26.3.3`.
2. Start it with the platform's realm and the demo accounts:

   ```powershell
   cd <repo>\fhir-server\keycloak
   .\start-keycloak.ps1 -KeycloakHome C:\tools\keycloak-26.3.3 -AdminUser kcadmin -AdminPassword '<choose one>' -DemoUsers
   ```

   On the first start the script:
   - generates random client secrets and passwords into `fhir-server\keycloak\local-secrets.json` (never
     committed; keep it private);
   - imports the realm `fhir`: the clients `fhir-portal`, `fhir-system`, `smart-app` and `x12-gateway`, and the
     roles `fhir-user`, `fhir-insurer`, `fhir-admin`, `fhir-system` and `x12-partner`;
   - with `-DemoUsers`, creates the demo accounts `admin.demo`, `staff.demo`, `insurer.demo` and `patient.demo`,
     plus the X12 test partner `test_270`. All the demo accounts share the password `demoPassword` from
     `local-secrets.json`; `test_270` uses `x12PartnerPassword`.

   Demo accounts are for development and evaluation only. Never import them on a production server.
3. The Keycloak console is at http://localhost:8180/admin; sign in with the administrator name and password you
   chose. Keycloak runs in development mode (`start-dev`); see section 11 for production.

Keep this window open, or start the script again later. Later starts reuse the existing realm and secrets.

## 6. FHIR server

1. Give the server its database login:

   ```powershell
   cd <repo>\fhir-server
   copy config\secrets.example.yaml config\secrets.yaml
   notepad config\secrets.yaml      # set spring.datasource.username / password (fhir_app and its password)
   ```

   `config/secrets.yaml` is ignored by git. Instead of the file you can set the environment variables
   `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`, and `FHIR_DB_URL` for another server or database.
2. Start the server:

   ```powershell
   mvn -Pboot spring-boot:run
   ```

   The first build downloads the dependencies and takes several minutes. The server is ready when
   http://localhost:8080/fhir/metadata answers. The `subscriber-id` search parameter is created and indexed by
   itself on the first start.
3. Check the SMART discovery document: http://localhost:8080/fhir/.well-known/smart-configuration

To build a deployable WAR file instead, run `mvn package -DskipTests`. It produces `target/ROOT.war`.

## 7. X12 gateway

1. Create the development TLS certificate and the gateway's secret file. This is done once. The script reads
   the `x12-gateway` client secret from `fhir-server\keycloak\local-secrets.json`:

   ```powershell
   cd <repo>\x12-gateway
   powershell -ExecutionPolicy Bypass -File scripts\setup-dev.ps1
   ```

   This writes `config\gateway-keystore.p12` (self-signed, for `localhost`) and `config\secrets.yml`. Both are
   ignored by git.
2. Start the gateway:

   ```powershell
   mvn spring-boot:run
   ```

3. Check the WSDL: https://localhost:8443/icgrtcore/services/Core/Core.wsdl. Your browser will warn about the
   self-signed certificate.

Trading partners are Keycloak users with the realm role `x12-partner`. They sign in with a WS-Security
UsernameToken (PasswordText), as CAQH CORE requires.

## 8. Portal

```powershell
cd <repo>\portal
composer install
copy .env.example .env
php artisan key:generate
php artisan migrate               # sessions and cache tables (SQLite file in database\)
npm install
npm run build
```

Edit `.env` and set `OIDC_CLIENT_SECRET` to `portalClientSecret` from `fhir-server\keycloak\local-secrets.json`.
The other defaults already point to the local FHIR server and Keycloak:

```dotenv
FHIR_BASE_URL=http://localhost:8080/fhir
OIDC_ISSUER=http://localhost:8180/realms/fhir
OIDC_CLIENT_ID=fhir-portal
OIDC_CLIENT_SECRET=<portalClientSecret>
OIDC_REDIRECT_URI=http://localhost:8000/auth/callback
```

Start it with `php artisan serve` and open http://localhost:8000. Sign in as `admin.demo` with the demo password.

If the portal runs at another address, add that address's `/auth/callback` to the *Valid redirect URIs* of the
`fhir-portal` client in Keycloak.

## 9. Sample data

The FHIR store starts empty. Two sample data sets are available, and you can load either or both. Everything in
them is fictitious.

**a) CAQH CORE test data** (payers, providers, members, plans and claims used by the X12 test suite), from the
X12 gateway:

```powershell
cd <repo>\x12-gateway
python tools\load_caqh_test_data.py              # add --replace to remove an earlier copy first
```

**b) Payer database import** (optional): reads payer tables from a SQL Server database `Elegibility` and loads
them into the FHIR store.
1. Create the database by running these scripts in order (`fhir-server\sql`):
   ```powershell
   cd <repo>\fhir-server\sql
   sqlcmd -S localhost -E -b -i create_elegibility_database.sql
   sqlcmd -S localhost -E -b -i create_payor_tables_elegibility.sql
   sqlcmd -S localhost -E -b -i create_fhir_resource_tables_elegibility.sql
   sqlcmd -S localhost -E -b -i seed_elegibility_sample.sql
   ```
   `create_elegibility_database.sql` drops an existing `Elegibility` database first. The seed loads a fictitious
   sample set (six insurers, five facilities, five practitioners, nine patients, 16 coverages, five claims) and
   can be run again; it replaces the rows. Give the SQL login from `payer.source` read access to the database.
2. Fill in `payer.source` in `config\secrets.yaml`.
3. In the portal, go to Administration → *Run import*. Alternatively, call `POST /fhir/$import-payer-data` with an
   administrator token.

The import only adds records that are missing, so you can run it again.

**c) Eligibility feeds** (optional): insurers that keep their active eligibility in the standard
`EligibilityImportFeed` database (table `dbo.eligibility_member`) on their own SQL Server are synchronised into the
FHIR store manually or on a schedule. To try it with fictitious members of the sample insurer:
1. Create the database with the table and the sample rows, and give a SQL login read access:
   ```powershell
   cd <repo>\fhir-server\sql
   sqlcmd -S localhost -E -b -i create_eligibility_import_feed.sql
   sqlcmd -S localhost -E -b -i sample_eligibility_import_feed.sql
   ```
   then `GRANT SELECT ON dbo.eligibility_member TO <login>` in `EligibilityImportFeed` (see the end of
   `create_eligibility_import_feed.sql`).
2. Add the source to `fhir-server\config\secrets.yaml` (example in `config\secrets.example.yaml`, insurer
   `urn:fhir-portal:payer-id|990000001` = the CAQH "Sample Payer" from step a), then restart the FHIR server.
3. In the portal, go to Administration → *Eligibility feeds* → *Run now*, and choose a schedule if you want it to
   run by itself.

The table format, the rules (insurer's data wins, members who leave are ended, safety limit) and the operations are
described in `fhir-server\docs\ELIGIBILITY-FEED.md`.

## 10. Check the installation

| Check | Expected |
|---|---|
| http://localhost:8080/fhir/metadata | the FHIR CapabilityStatement |
| http://localhost:8080/fhir/Patient | `401`: a token is required |
| http://localhost:8000 → sign in as `admin.demo` | the dashboard; Patients lists the sample data |
| https://localhost:8443/icgrtcore/services/Core/Core.wsdl | the CAQH CORE WSDL |

**CAQH CORE conformance tests** (SoapUI 5.9; needs the CAQH test data of step 9a):

```powershell
cd <repo>\x12-gateway
$s = Get-Content ..\fhir-server\keycloak\local-secrets.json -Raw | ConvertFrom-Json
& '<SoapUI folder>\bin\testrunner.bat' -r -a "-PpartnerPassword=$($s.x12PartnerPassword)" soapui-tests\core-conformance-soapui-project.xml
```

Expected: 3 test cases, 30 steps, 146 assertions, 0 failed. They cover the CORE envelope rules, 270/271 and
276/277 (see `x12-gateway/README.md`). In the SoapUI window, set the project property `partnerPassword` before
running and don't save the project afterwards, so that the password is not written into the file.

Unit tests: `mvn test` in `fhir-server` and in `x12-gateway`, and `php artisan test` in `portal`.

## 11. Production

This guide sets up a development system. Before it handles real patient data:

- **Certificate and settings**: set up the shared platform folder (`fhir-server\docs\ADMINISTRATION.md`): every
  app reads the TLS certificate and the administrator settings from it. Then, as an administrator in the portal,
  install the certificate (Administration → Certificate: a `.pfx` or PEM files, checked before it is installed),
  set the public addresses and turn HTTPS on (Administration → Settings), and restart the FHIR server, the X12
  gateway and Keycloak once. Later renewals need no restart: the apps pick up a replaced certificate by themselves
  (or from a renewal tool: `php artisan platform:certificate install <file>`).

- **Keycloak**: run `kc.bat start` (not `start-dev`) with its own database and HTTPS. Do not import the demo users,
  and create your own administrator. Regenerate every client secret and keep them in a secret store.
- **FHIR server**: set `smart.issuer` to Keycloak's public address. Use `encrypt=true` on the SQL Server
  connection, and restrict CORS (`hapi.fhir.cors.allowed_origin`) to the portal's address. Keep
  `smart.enabled=true`.
- **X12 gateway**: replace the self-signed certificate with one from a trusted CA (`server.ssl.*` or
  `GATEWAY_KEYSTORE`). Create one Keycloak user with the `x12-partner` role per trading partner, and remove
  `test_270`.
- **Portal**: set `APP_ENV=production` and `APP_DEBUG=false`, and serve it through a web server (IIS, Apache or
  nginx with PHP-FPM) over HTTPS.
- **HIPAA**: the platform provides access control, encryption in transit, audit events (`AuditEvent`) and logs
  without PHI payloads. Your organization stays responsible for the rest: risk analysis, business associate
  agreements, backups, key management, monitoring and access reviews.

## 12. Troubleshooting

| Symptom | Cause and fix |
|---|---|
| The FHIR server cannot connect to the database | SQL Server's TCP/IP is off or SQL Server authentication is disabled: turn on both in SQL Server Configuration Manager / Management Studio and restart the service. |
| Port already in use | Another program uses 8080, 8180, 8443 or 8000: stop it, or change the port (`server.port`, `-Port` of `start-keycloak.ps1`, `GATEWAY_PORT`, `php artisan serve --port`). |
| Portal: "invalid redirect uri" from Keycloak | Add the portal's `/auth/callback` address to the `fhir-portal` client. |
| Portal: sign-in works but pages show 401 | `OIDC_CLIENT_SECRET` does not match Keycloak, or the user has no `fhir-user` role. |
| X12 answers: "The security token could not be authenticated or authorized" | Wrong partner name or password, the user lacks the `x12-partner` role, or Keycloak is not reachable. |
| `setup-dev.ps1`: "x12GatewayClientSecret missing" | Start Keycloak once more with `start-keycloak.ps1`; it adds missing secrets. |
| `python tools\load_caqh_test_data.py`: HTTP 401 | Keycloak is not running, or the FHIR server was started before Keycloak. |
