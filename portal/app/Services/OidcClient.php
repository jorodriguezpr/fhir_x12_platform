<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Services;

use Illuminate\Support\Facades\Http;
use Illuminate\Support\Str;
use RuntimeException;

/**
 * Sign-in with the platform's authorization server (Keycloak) using OpenID Connect:
 * authorization code flow with PKCE (S256), as SMART on FHIR requires.
 *
 * Tokens stay in the server-side session; the browser only gets the session cookie.
 */
class OidcClient
{
    private ?array $discovery = null;

    public function __construct(private readonly array $config)
    {
    }

    /** The authorization server's endpoints (/.well-known/openid-configuration). */
    public function discovery(): array
    {
        if ($this->discovery === null) {
            // On one server the portal asks Keycloak over its internal address (discovery_base); the browser
            // endpoints in the answer still carry the public address.
            $url = (($this->config['discovery_base'] ?? null) ?: $this->config['issuer']).'/.well-known/openid-configuration';
            $this->discovery = cache()->remember('oidc.discovery.'.md5($url), 3600, function () use ($url) {
                $response = Http::timeout(10)->acceptJson()->get($url);
                if (! $response->ok()) {
                    throw new RuntimeException('The sign-in server is not reachable ('.$url.').');
                }

                return $response->json();
            });
        }

        return $this->discovery;
    }

    /**
     * Builds the login URL and the values to keep in the session until the callback.
     *
     * @return array{url: string, state: string, verifier: string, nonce: string}
     */
    public function beginLogin(): array
    {
        $state = Str::random(40);
        $nonce = Str::random(40);
        $verifier = Str::random(96);
        $challenge = rtrim(strtr(base64_encode(hash('sha256', $verifier, true)), '+/', '-_'), '=');

        $query = http_build_query([
            'response_type' => 'code',
            'client_id' => $this->config['client_id'],
            'redirect_uri' => $this->config['redirect_uri'],
            'scope' => $this->config['scopes'],
            'state' => $state,
            'nonce' => $nonce,
            'code_challenge' => $challenge,
            'code_challenge_method' => 'S256',
            'aud' => config('fhir.base_url'),
        ], '', '&', PHP_QUERY_RFC3986);

        return [
            'url' => $this->discovery()['authorization_endpoint'].'?'.$query,
            'state' => $state,
            'verifier' => $verifier,
            'nonce' => $nonce,
        ];
    }

    /** Exchanges the authorization code for tokens. */
    public function exchangeCode(string $code, string $verifier): array
    {
        return $this->tokenRequest([
            'grant_type' => 'authorization_code',
            'code' => $code,
            'redirect_uri' => $this->config['redirect_uri'],
            'code_verifier' => $verifier,
        ]);
    }

    public function refresh(string $refreshToken): array
    {
        return $this->tokenRequest([
            'grant_type' => 'refresh_token',
            'refresh_token' => $refreshToken,
        ]);
    }

    /** Where to send the browser to end the Keycloak session too. */
    public function logoutUrl(?string $idToken, string $returnTo): ?string
    {
        $endpoint = $this->discovery()['end_session_endpoint'] ?? null;
        if (! $endpoint) {
            return null;
        }

        return $endpoint.'?'.http_build_query(array_filter([
            'client_id' => $this->config['client_id'],
            'id_token_hint' => $idToken,
            'post_logout_redirect_uri' => $returnTo,
        ]));
    }

    /**
     * Reads the claims of a token received directly from the token endpoint over the back channel.
     * The FHIR server verifies every access token's signature itself; the portal only uses the
     * claims for display and for choosing which pages to show.
     */
    public static function claims(string $jwt): array
    {
        $parts = explode('.', $jwt);
        if (count($parts) < 2) {
            return [];
        }
        $json = base64_decode(strtr($parts[1], '-_', '+/'), true);

        return $json === false ? [] : (json_decode($json, true) ?: []);
    }

    private function tokenRequest(array $params): array
    {
        $response = Http::asForm()->timeout(15)
            ->withBasicAuth($this->config['client_id'], (string) $this->config['client_secret'])
            ->post($this->discovery()['token_endpoint'], $params);

        if (! $response->ok()) {
            throw new RuntimeException('Sign-in failed: '.($response->json('error_description') ?? $response->json('error') ?? 'HTTP '.$response->status()));
        }

        return $response->json();
    }
}
