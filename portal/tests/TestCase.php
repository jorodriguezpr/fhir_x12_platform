<?php
// Based on the Laravel application skeleton (MIT, Copyright (c) Taylor Otwell).
// Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net; changes under Apache-2.0
// SPDX-License-Identifier: Apache-2.0 AND MIT

namespace Tests;

use Illuminate\Foundation\Testing\TestCase as BaseTestCase;

abstract class TestCase extends BaseTestCase
{
    protected const FHIR = 'http://fhir.test/fhir';

    protected const ISSUER = 'http://auth.test/realms/fhir';

    protected function setUp(): void
    {
        parent::setUp();
        config([
            'fhir.base_url' => self::FHIR,
            'fhir.oidc.issuer' => self::ISSUER,
            'fhir.oidc.client_id' => 'fhir-portal',
            'fhir.oidc.client_secret' => 'test-secret',
            'fhir.oidc.redirect_uri' => 'http://localhost/auth/callback',
        ]);
        $this->withoutVite();
    }

    /** An (unsigned) JWT with these claims: the portal only reads claims, the FHIR server verifies signatures. */
    protected static function jwt(array $claims): string
    {
        $enc = fn ($v) => rtrim(strtr(base64_encode(json_encode($v)), '+/', '-_'), '=');

        return $enc(['alg' => 'none']).'.'.$enc($claims + ['exp' => time() + 3600]).'.sig';
    }

    /** Puts a signed-in user in the session. */
    protected function signIn(array $roles = ['fhir-user'], ?string $patient = null, array $extraClaims = []): static
    {
        $claims = $extraClaims + ['preferred_username' => 'tester', 'name' => 'Test User', 'realm_access' => ['roles' => $roles],
            'scope' => 'openid user/*.cruds'];
        if ($patient) {
            $claims['patient'] = $patient;
        }

        return $this->withSession(['oidc' => [
            'access_token' => self::jwt($claims),
            'refresh_token' => 'refresh',
            'id_token' => self::jwt(['nonce' => 'n']),
            'expires_at' => time() + 3600,
        ]]);
    }

    protected static function bundle(array $resources, ?int $total = null): array
    {
        return ['resourceType' => 'Bundle', 'type' => 'searchset', 'total' => $total ?? count($resources),
            'entry' => array_map(fn ($r) => ['resource' => $r, 'search' => ['mode' => 'match']], $resources)];
    }
}
