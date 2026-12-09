<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Platform;

use Illuminate\Http\Client\PendingRequest;
use Illuminate\Support\Facades\Http;
use RuntimeException;

/**
 * Keycloak's admin API for the Administration pages: X12 trading partner accounts (users with the x12-partner realm
 * role) and client secret rotation. Signs in as the confidential client fhir-platform-admin of the platform realm
 * (created by "php artisan platform:keycloak-setup"; its secret is the platform secret keycloak.client.fhir-platform-admin),
 * over Keycloak's internal address on this server.
 */
class KeycloakAdmin
{
    public const CLIENT = 'fhir-platform-admin';

    public const SECRET = 'keycloak.client.fhir-platform-admin';

    public const PARTNER_ROLE = 'x12-partner';

    /** Roles of realm-management the admin client needs (users for partners, clients for secret rotation). */
    public const ROLES = ['view-users', 'query-users', 'manage-users', 'view-clients', 'query-clients', 'manage-clients', 'view-realm'];

    private ?string $token = null;

    public function __construct(private readonly PlatformSettings $settings)
    {
    }

    public function configured(): bool
    {
        return $this->settings->hasSecret(self::SECRET);
    }

    public function realm(): string
    {
        return (string) $this->settings->get('realm', 'fhir');
    }

    public function base(): string
    {
        return rtrim((string) $this->settings->get('internal.keycloak'), '/');
    }

    private function api(): PendingRequest
    {
        if ($this->token === null) {
            $secret = $this->settings->secret(self::SECRET);
            if ($secret === null) {
                throw new RuntimeException('Keycloak administration is not set up: run "php artisan platform:keycloak-setup" once.');
            }
            $r = Http::asForm()->timeout(15)->post($this->base().'/realms/'.$this->realm().'/protocol/openid-connect/token',
                ['grant_type' => 'client_credentials', 'client_id' => self::CLIENT, 'client_secret' => $secret]);
            if (! $r->ok()) {
                throw new RuntimeException('Keycloak refused the administration client ('.$r->status().'): run "php artisan platform:keycloak-setup" again.');
            }
            $this->token = (string) $r->json('access_token');
        }

        return Http::withToken($this->token)->acceptJson()->timeout(15)->baseUrl($this->base().'/admin/realms/'.$this->realm());
    }

    private static function ok($response, string $what): mixed
    {
        if (! $response->successful()) {
            $msg = $response->json('errorMessage') ?? $response->json('error') ?? $response->status();
            throw new RuntimeException("{$what} failed: {$msg}");
        }

        return $response->json();
    }

    // ------------------------------------------------------------------ X12 trading partners

    /** @return list<array{id, username, name, email, enabled, created}> */
    public function partners(): array
    {
        $users = self::ok($this->api()->get('roles/'.self::PARTNER_ROLE.'/users', ['briefRepresentation' => 'false', 'max' => 1000]), 'Listing the partners') ?? [];
        $out = array_map(fn ($u) => [
            'id' => $u['id'], 'username' => $u['username'], 'enabled' => (bool) ($u['enabled'] ?? false),
            'name' => $u['attributes']['x12PartnerName'][0] ?? ($u['firstName'] ?? ''), 'email' => $u['email'] ?? '',
            'created' => isset($u['createdTimestamp']) ? gmdate('Y-m-d', intdiv((int) $u['createdTimestamp'], 1000)) : null,
        ], $users);
        usort($out, fn ($a, $b) => strcmp($a['username'], $b['username']));

        return $out;
    }

    /** Creates a partner account; returns its generated password (shown once). */
    public function createPartner(string $username, string $name, ?string $email): string
    {
        $user = ['username' => $username, 'enabled' => true, 'firstName' => $name, 'lastName' => 'X12 partner',
            'attributes' => ['x12PartnerName' => [$name]]];
        if ($email) {
            $user['email'] = $email;
            $user['emailVerified'] = true;
        }
        $r = $this->api()->post('users', $user);
        if ($r->status() === 409) {
            throw new RuntimeException("An account named {$username} already exists.");
        }
        self::ok($r, 'Creating the partner');
        $id = self::ok($this->api()->get('users', ['username' => $username, 'exact' => 'true']), 'Finding the partner')[0]['id'] ?? null;
        if ($id === null) {
            throw new RuntimeException('The partner account was not found after it was created.');
        }
        $role = self::ok($this->api()->get('roles/'.self::PARTNER_ROLE), 'Reading the partner role');
        self::ok($this->api()->post("users/{$id}/role-mappings/realm", [$role]), 'Giving the partner role');

        return $this->setPassword($id);
    }

    public function setPartnerEnabled(string $id, bool $enabled): void
    {
        $this->mustBePartner($id);
        self::ok($this->api()->put("users/{$id}", ['enabled' => $enabled]), $enabled ? 'Enabling the partner' : 'Disabling the partner');
    }

    /** A new password for a partner; returned once. */
    public function resetPartnerPassword(string $id): string
    {
        $this->mustBePartner($id);

        return $this->setPassword($id);
    }

    public function deletePartner(string $id): void
    {
        $this->mustBePartner($id);
        self::ok($this->api()->delete("users/{$id}"), 'Removing the partner');
    }

    /** Only accounts with the partner role may be changed from this page. */
    private function mustBePartner(string $id): void
    {
        if (! preg_match('/^[0-9a-f-]{36}$/', $id)) {
            throw new RuntimeException('Unknown partner.');
        }
        $roles = self::ok($this->api()->get("users/{$id}/role-mappings/realm"), 'Reading the account') ?? [];
        if (! in_array(self::PARTNER_ROLE, array_column($roles, 'name'), true)) {
            throw new RuntimeException('That account is not an X12 trading partner.');
        }
    }

    private function setPassword(string $id): string
    {
        $password = self::password();
        self::ok($this->api()->put("users/{$id}/reset-password", ['type' => 'password', 'value' => $password, 'temporary' => false]),
            'Setting the password');

        return $password;
    }

    /** 24 characters: upper, lower, digits and a symbol (fits common password policies). */
    public static function password(): string
    {
        $sets = ['ABCDEFGHJKLMNPQRSTUVWXYZ', 'abcdefghijkmnpqrstuvwxyz', '23456789', '-_.!'];
        $chars = [];
        foreach ($sets as $set) {
            $chars[] = $set[random_int(0, strlen($set) - 1)];
        }
        $all = implode('', array_slice($sets, 0, 3));
        while (count($chars) < 24) {
            $chars[] = $all[random_int(0, strlen($all) - 1)];
        }
        for ($i = count($chars) - 1; $i > 0; $i--) {
            $j = random_int(0, $i);
            [$chars[$i], $chars[$j]] = [$chars[$j], $chars[$i]];
        }

        return implode('', $chars);
    }

    // ------------------------------------------------------------------ client secrets

    /** Has Keycloak generate a new secret for a client; returns it. The old secret stops working at once. */
    public function rotateClientSecret(string $clientId): string
    {
        $found = self::ok($this->api()->get('clients', ['clientId' => $clientId]), 'Finding the client') ?? [];
        if (! isset($found[0]['id'])) {
            throw new RuntimeException("Keycloak has no client {$clientId}.");
        }
        $secret = self::ok($this->api()->post("clients/{$found[0]['id']}/client-secret"), 'Generating the secret')['value'] ?? null;
        if (! $secret) {
            throw new RuntimeException('Keycloak returned no secret.');
        }

        return $secret;
    }
}
