<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class SignInTest extends TestCase
{
    private function fakeDiscovery(): void
    {
        Http::fake([
            self::ISSUER.'/.well-known/openid-configuration' => Http::response([
                'authorization_endpoint' => self::ISSUER.'/protocol/openid-connect/auth',
                'token_endpoint' => self::ISSUER.'/protocol/openid-connect/token',
                'end_session_endpoint' => self::ISSUER.'/protocol/openid-connect/logout',
            ]),
            self::ISSUER.'/protocol/openid-connect/token' => Http::response([
                'access_token' => self::jwt(['realm_access' => ['roles' => ['fhir-user']], 'preferred_username' => 'staff']),
                'refresh_token' => 'r1', 'id_token' => self::jwt(['nonce' => 'NONCE']), 'expires_in' => 300,
            ]),
        ]);
    }

    public function test_pages_need_a_signed_in_user(): void
    {
        $this->get('/')->assertRedirect(route('login'));
        $this->get('/claims')->assertRedirect(route('login'));
        $this->get('/login')->assertOk()->assertSee('Sign in');
    }

    public function test_login_redirects_to_the_authorization_server_with_pkce(): void
    {
        $this->fakeDiscovery();
        $response = $this->post('/login');
        $url = $response->headers->get('Location');
        $this->assertStringStartsWith(self::ISSUER.'/protocol/openid-connect/auth?', $url);
        parse_str(parse_url($url, PHP_URL_QUERY), $q);
        $this->assertSame('code', $q['response_type']);
        $this->assertSame('S256', $q['code_challenge_method']);
        $this->assertSame('fhir-portal', $q['client_id']);
        $pending = session('oidc_login');
        $expected = rtrim(strtr(base64_encode(hash('sha256', $pending['verifier'], true)), '+/', '-_'), '=');
        $this->assertSame($expected, $q['code_challenge']);
        $this->assertSame($pending['state'], $q['state']);
    }

    public function test_callback_with_a_wrong_state_is_refused(): void
    {
        $this->fakeDiscovery();
        $this->withSession(['oidc_login' => ['state' => 'S1', 'verifier' => 'v', 'nonce' => 'NONCE']])
            ->get('/auth/callback?code=abc&state=OTHER')
            ->assertRedirect(route('login'));
        $this->assertNull(session('oidc.access_token'));
        Http::assertNotSent(fn ($r) => str_contains($r->url(), '/token'));
    }

    public function test_callback_exchanges_the_code_with_the_verifier(): void
    {
        $this->fakeDiscovery();
        $this->withSession(['oidc_login' => ['state' => 'S1', 'verifier' => 'VERIFIER', 'nonce' => 'NONCE']])
            ->get('/auth/callback?code=abc&state=S1')
            ->assertRedirect(route('dashboard'));
        $this->assertNotNull(session('oidc.access_token'));
        Http::assertSent(fn ($r) => str_contains($r->url(), '/token') && $r['code_verifier'] === 'VERIFIER' && $r['code'] === 'abc');
    }

    public function test_a_bad_nonce_is_refused(): void
    {
        $this->fakeDiscovery();
        $this->withSession(['oidc_login' => ['state' => 'S1', 'verifier' => 'v', 'nonce' => 'DIFFERENT']])
            ->get('/auth/callback?code=abc&state=S1')
            ->assertRedirect(route('login'));
        $this->assertNull(session('oidc.access_token'));
    }
}
