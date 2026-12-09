<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

// FHIR server and sign-in (SMART on FHIR / OpenID Connect) settings. Values come from .env.

return [

    // Base URL of the FHIR R4 server, e.g. http://localhost:8080/fhir
    'base_url' => rtrim(env('FHIR_BASE_URL', 'http://localhost:8080/fhir'), '/'),

    // Seconds to wait for the FHIR server
    'timeout' => (int) env('FHIR_TIMEOUT', 30),

    'oidc' => [
        // Keycloak realm (the token issuer), e.g. http://localhost:8180/realms/fhir
        'issuer' => rtrim(env('OIDC_ISSUER', 'http://localhost:8180/realms/fhir'), '/'),
        'client_id' => env('OIDC_CLIENT_ID', 'fhir-portal'),
        'client_secret' => env('OIDC_CLIENT_SECRET'),
        'redirect_uri' => env('OIDC_REDIRECT_URI', 'http://localhost:8000/auth/callback'),
        // Staff ask for user/ scopes; the FHIR server only honours them for users with the fhir-user role.
        'scopes' => env('OIDC_SCOPES', 'openid profile email fhirUser user/*.cruds patient/*.rs launch/patient'),
    ],

];
