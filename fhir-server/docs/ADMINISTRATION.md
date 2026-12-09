<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# Platform administration: certificate and settings

All apps of the platform (FHIR server, X12 gateway, Keycloak, portal) run on one server and share one **platform
folder**. It holds the TLS certificate, the settings administrators maintain, and the passwords (encrypted).
Administrators manage it on the portal: **Administration → Certificate, Settings, Feed sources, X12 partners and
Connections**.

## The platform folder

| Path | What |
|---|---|
| `settings.json` | Settings every app reads: public and internal addresses, HTTPS on/off, CORS, certificate warning days. Each save raises its `revision`. |
| `secrets.json` | Passwords, each encrypted (AES-256-GCM, the secret's name bound to its value). |
| `platform.key` | The 32-byte key of `secrets.json`, created on first use. |
| `certs/current/` | `fullchain.pem` (certificate + intermediates), `privkey.pem`, `certificate.pfx` (password in the secret `tls.pfxPassword`), `certificate.json`. |
| `certs/history/<time>/` | Every replaced certificate, restorable. |
| `status/<app>.json` | Written by each app when it starts: settings revision, HTTPS, port. |
| `audit.log` | Who changed what and when (never secret values). |

**Set it up** (once): create a folder, e.g. `C:\FhirPlatform`, that only administrators and the accounts the apps
run under can read, then point every app at it:

| App | Setting |
|---|---|
| Portal | `PLATFORM_HOME=C:\FhirPlatform` in `.env` |
| FHIR server | `platform.home: C:/FhirPlatform` in `config/secrets.yaml` (or the `PLATFORM_HOME` environment variable) |
| X12 gateway | `platform.home: C:/FhirPlatform` in `config/secrets.yml` (or `PLATFORM_HOME`) |
| Keycloak | `start-keycloak.ps1 -PlatformHome C:\FhirPlatform` (or `PLATFORM_HOME`) |

Until the first save on the Settings page there is no `settings.json`, and every app keeps its own configuration.

**Protect it.** `privkey.pem` is the unencrypted private key (the apps need it to reload the certificate by
themselves), and `platform.key` decrypts `secrets.json`. The encryption keeps passwords out of plain-text files,
screens and copies of single files; anyone who can read the whole folder can still use them. Give the folder
NTFS permissions for administrators and the service accounts only, and include it in encrypted backups.

## Certificate

**Administration → Certificate** shows the installed certificate (names, issuer, dates, days left, fingerprint)
and, for every public address, the certificate the app is serving right now.

- **Install a new certificate**: a `.pfx` / `.p12` with its password, or PEM files (certificate followed by its
  intermediates, plus the private key). Before anything changes it is checked: the key belongs to the certificate,
  the chain is in issuing order, it is valid today, the key has at least 2048 bits (RSA), and it covers every host
  name of the public addresses (wildcards cover one label). Warnings (self-signed, no intermediates, expires soon)
  are shown after installing.
- **Restore**: every replaced certificate stays under *Earlier certificates*.
- **Self-signed**: for trying HTTPS before the real certificate arrives (browsers and partners will warn).

**No restarts.** The FHIR server and the X12 gateway watch the files and switch within seconds after they stop
changing; Keycloak checks every minute. Reload the Certificate page: every address should show *installed
certificate*.

**Portal over HTTPS.** In production the portal is served by IIS, Apache or nginx. Point the web server at the same
files (`ssl_certificate .../certs/current/fullchain.pem; ssl_certificate_key .../certs/current/privkey.pem` for
nginx, `SSLCertificateFile` / `SSLCertificateKeyFile` for Apache) and reload it after a renewal; IIS imports
`certificate.pfx`.

**From a script / automatic renewal** (win-acme, certbot): the same checks from the command line:

```powershell
cd <portal>
php artisan platform:certificate install C:\certs\renewed.pfx      # asks for the password,
                                                                  # or PLATFORM_CERT_PASSWORD
php artisan platform:certificate install fullchain.pem --key=privkey.pem
php artisan platform:certificate show | history | restore <id> | self-signed
```

The Administration overview warns when the certificate expires within the warning days (Settings).

## Settings

**Administration → Settings** shows every app with the settings revision it started with (*restart to apply*
when it is older) and the settings:

| Setting | Used by |
|---|---|
| **Public addresses** of the portal, FHIR server, Keycloak and X12 gateway: what people and partners use. With HTTPS on, the FHIR server, Keycloak and the gateway listen on the port of their https:// address. | FHIR server (port, SMART issuer = Keycloak's address), gateway (port), Keycloak (port, issuer name), portal (sign-in) |
| **HTTPS** on/off (needs an installed certificate), certificate warning days | all |
| **Browser access (CORS)**: web applications allowed to call the FHIR API from a browser, or `*` | FHIR server |
| **Internal addresses**: how the apps reach each other on this server (plain HTTP on localhost) | portal, gateway, FHIR server (signing keys), Keycloak (HTTP port) |

With HTTPS on, the FHIR server serves HTTPS on its public port and keeps plain HTTP on its internal port for
127.0.0.1 only; Keycloak keeps its internal HTTP port and names its public address as the token issuer. Traffic
between the apps never leaves the server.

The portal applies saved settings at once. The FHIR server, the X12 gateway and Keycloak read them when they
start: restart them after saving (the Settings page shows which still need it). Changing the portal's public
address also needs the new address in the Keycloak client `fhir-portal` (valid redirect URIs, web origins).

The settings rank above the apps' own configuration files but below environment variables and command-line
arguments, so an environment variable such as `SMART_ISSUER` still wins.

## Feed sources

**Administration → Feed sources** keeps the insurers' eligibility tables (see ELIGIBILITY-FEED.md): name (permanent),
insurance company, SQL Server, port, database, table, read-only login and password (stored encrypted as
`feed.<name>.password`), encryption options, safety limit, enabled. **Test** connects with the saved values and checks
the table and the insurance company without changing anything. The FHIR server reads the list at every run:
changes apply without a restart. A disabled source is neither run manually nor on its schedule; removing a source
keeps the patients and coverages it created.

Once the list exists on this page it replaces `eligibility-feed.sources` of the FHIR server's configuration file.
Sources still defined there are offered for take-over (their settings are copied; enter each password).

## X12 partners

**Administration → X12 partners** creates, disables, removes and gives a new password to the accounts trading
partners use in the CAQH CORE envelope (Keycloak users with the realm role `x12-partner`). Passwords are generated
(24 characters) and shown once. The page only ever changes accounts that have the partner role. The gateway
remembers a successful sign-in for up to 5 minutes, so a disabled account or a new password takes effect within that
time.

**Set up once** (also needed for client secret rotation): the portal signs in to Keycloak's admin API with its own
confidential client, `fhir-platform-admin`, which only has the realm-management roles view/query/manage users,
view/query/manage clients and view realm. Create it on the server:

```powershell
cd <portal>
php artisan platform:keycloak-setup --admin-user=<Keycloak administrator>   # asks for the password
```

The administrator password is used once and not stored; the client's secret is stored encrypted
(`keycloak.client.fhir-platform-admin`). Running the command again repairs the client and replaces its secret.

## Connections

**Administration → Connections**:

- **FHIR database** and **payer database**: SQL Server, port, database, login, password (encrypted as
  `db.fhir.password` / `db.payer.password`), encryption options. **Test** connects with the saved values. They are
  used when the FHIR server restarts; until then (or after *Stop managing here*) it uses its configuration file.
  A connection without a readable password is ignored (and logged), so the server never starts with half a setting.
  Test the FHIR database before restarting: a wrong value stops the FHIR server from starting.
- **Sign-in client secrets**: *Rotate* has Keycloak generate a new secret; the old one stops working at once.

  | Client | Used by | New secret applies |
  |---|---|---|
  | `fhir-portal` | the portal sign-in | at once (the portal reads it from the platform folder) |
  | `x12-gateway` | the X12 gateway | at its next token request (it reads it from the platform folder) |
  | `fhir-system` | scripts and other systems | shown once: update them (e.g. `keycloak/local-secrets.json`) |
  | `fhir-platform-admin` | these Administration pages | at once |
