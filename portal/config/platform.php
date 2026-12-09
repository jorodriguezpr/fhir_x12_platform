<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

/*
 * Platform administration: the shared platform folder (PLATFORM_HOME) holds the settings, the encrypted secrets
 * and the TLS certificate that the FHIR server, the X12 gateway, Keycloak and this portal all use.
 * See docs/ADMINISTRATION.md of the FHIR server.
 */
return [
    'home' => env('PLATFORM_HOME'),

    // Where this portal's own TLS endpoint can be checked (when it is served over HTTPS by IIS, Apache or nginx).
    'probe_timeout' => (int) env('PLATFORM_PROBE_TIMEOUT', 3),

    // About page
    'version' => '1.0.0',
    'developer' => [
        'name' => 'Jose Rodriguez Arroyo',
        'email' => 'jrpcone@gmail.com',
        'github' => 'https://github.com/jorodriguezpr',
        'website' => 'https://microrepair.net',
    ],
];
