# Copyright 2026 Jose Rodriguez Arroyo
# Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
# SPDX-License-Identifier: Apache-2.0
#
# Starts Keycloak (the OAuth2 / SMART on FHIR authorization server) WITHOUT Docker.
# Needs Java 17+ and the Keycloak distribution (zip from https://www.keycloak.org/downloads, unpacked).
#
#   .\start-keycloak.ps1 -KeycloakHome C:\tools\keycloak-26.3.3
#
# First start: imports the "fhir" realm (fhir-realm.json) and, with -DemoUsers, the demo accounts
# (fhir-users-0.json), and creates a temporary console admin from -AdminUser / -AdminPassword
# (or the KC_BOOTSTRAP_ADMIN_USERNAME / KC_BOOTSTRAP_ADMIN_PASSWORD environment variables).
# Development mode (start-dev) keeps its data in <KeycloakHome>\data. For production use
# "kc.bat start" with a real database (KC_DB=mssql ...) and HTTPS: see docs/SECURITY.md.

param(
    [string]$KeycloakHome = $env:KEYCLOAK_HOME,
    [int]$Port = 8180,
    [string]$AdminUser = $env:KC_BOOTSTRAP_ADMIN_USERNAME,
    [string]$AdminPassword = $env:KC_BOOTSTRAP_ADMIN_PASSWORD,
    [string]$PlatformHome = $env:PLATFORM_HOME,
    [switch]$DemoUsers
)
# With a platform folder (-PlatformHome or PLATFORM_HOME, see docs/ADMINISTRATION.md) the addresses and TLS come
# from its settings.json: internal HTTP port for the apps on this server, and with TLS on HTTPS on the public
# port with the platform certificate (checked for a replacement every minute).

$ErrorActionPreference = 'Stop'
if (-not $KeycloakHome) { throw 'Give -KeycloakHome (the unpacked Keycloak folder) or set KEYCLOAK_HOME.' }
$kc = Join-Path $KeycloakHome 'bin\kc.bat'
if (-not (Test-Path $kc)) { throw "Keycloak not found: $kc" }

# Realm files to import (Keycloak skips a realm that already exists)
$import = Join-Path $KeycloakHome 'data\import'
New-Item -ItemType Directory -Force $import | Out-Null
Copy-Item (Join-Path $PSScriptRoot 'fhir-realm.json') $import -Force
if ($DemoUsers) {
    Copy-Item (Join-Path $PSScriptRoot 'fhir-users-0.json') $import -Force
    Write-Host 'Demo users will be imported (admin.demo, staff.demo, insurer.demo, patient.demo). Development only.'
} else {
    Remove-Item (Join-Path $import 'fhir-users-0.json') -ErrorAction SilentlyContinue
}

# Client secrets and the demo password are NOT in the realm files: they hold ${FHIR_...} placeholders that
# Keycloak fills from environment variables during the import. The values are generated once, at random,
# into local-secrets.json next to this script (git-ignored). The portal's OIDC_CLIENT_SECRET must match
# portalClientSecret. The import only happens when the realm does not exist yet.
$secretsFile = Join-Path $PSScriptRoot 'local-secrets.json'
function New-RandomSecret([int]$bytes = 32) {
    $b = New-Object byte[] $bytes
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
    ([Convert]::ToBase64String($b)).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}
if (-not (Test-Path $secretsFile)) {
    $new = [ordered]@{
        portalClientSecret = New-RandomSecret
        systemClientSecret = New-RandomSecret
        demoPassword       = 'Demo-' + (New-RandomSecret 12) + '9!'
    }
    [IO.File]::WriteAllText($secretsFile, ($new | ConvertTo-Json), (New-Object Text.UTF8Encoding $false))
    Write-Host "Generated new secrets in $secretsFile (keep it private; never commit it)."
}
$secrets = Get-Content $secretsFile -Raw | ConvertFrom-Json
# secrets added later (X12 gateway): generated once and appended to the same file
$changed = $false
foreach ($name in 'x12GatewayClientSecret', 'x12PartnerPassword') {
    if (-not $secrets.$name) {
        $secrets | Add-Member -NotePropertyName $name -NotePropertyValue (New-RandomSecret 24)
        $changed = $true
    }
}
if ($changed) { [IO.File]::WriteAllText($secretsFile, ($secrets | ConvertTo-Json), (New-Object Text.UTF8Encoding $false)) }
$env:X12_GATEWAY_CLIENT_SECRET = $secrets.x12GatewayClientSecret
$env:X12_PARTNER_PASSWORD = $secrets.x12PartnerPassword
$env:FHIR_PORTAL_CLIENT_SECRET = $secrets.portalClientSecret
$env:FHIR_SYSTEM_CLIENT_SECRET = $secrets.systemClientSecret
$env:FHIR_DEMO_PASSWORD = $secrets.demoPassword

if ($AdminUser -and $AdminPassword) {
    $env:KC_BOOTSTRAP_ADMIN_USERNAME = $AdminUser
    $env:KC_BOOTSTRAP_ADMIN_PASSWORD = $AdminPassword
}

$extra = @()
$public = "http://localhost:$Port"
if ($PlatformHome -and (Test-Path (Join-Path $PlatformHome 'settings.json'))) {
    $s = Get-Content (Join-Path $PlatformHome 'settings.json') -Raw | ConvertFrom-Json
    if ($s.internal.keycloak) { $Port = ([Uri]$s.internal.keycloak).Port }
    if ($s.addresses.keycloak) { $public = $s.addresses.keycloak.TrimEnd('/') }
    $cert = Join-Path $PlatformHome 'certs\current\fullchain.pem'
    $key = Join-Path $PlatformHome 'certs\current\privkey.pem'
    $tls = [bool]$s.tls.enabled -and (Test-Path $cert) -and (Test-Path $key)
    if ([bool]$s.tls.enabled -and -not $tls) {
        Write-Warning "TLS is on in the platform settings but no certificate is installed in $PlatformHome\certs\current: plain HTTP only."
    }
    if ($tls) {
        $extra += '--https-port', ([Uri]$public).Port, '--https-certificate-file', $cert, '--https-certificate-key-file', $key,
                  '--https-certificates-reload-period', '1m'
    }
    if ($public -ne "http://localhost:$Port") {
        # tokens name the public address as issuer; the apps on this server keep using the internal HTTP port
        $extra += '--hostname', $public, '--hostname-backchannel-dynamic', 'true'
    }
    $status = [ordered]@{ app = 'keycloak'; startedAt = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ');
        settingsRevision = [int]$s.revision; tls = $tls; platformCertificate = $tls; port = $Port; pid = $PID }
    New-Item -ItemType Directory -Force (Join-Path $PlatformHome 'status') | Out-Null
    [IO.File]::WriteAllText((Join-Path $PlatformHome 'status\keycloak.json'), ($status | ConvertTo-Json),
        (New-Object Text.UTF8Encoding $false))
}

Write-Host "Keycloak on http://localhost:$Port (internal)$(if ($public -ne "http://localhost:$Port") { " and $public (public)" })  console: $public/admin"
& $kc start-dev --http-port $Port --import-realm @extra
