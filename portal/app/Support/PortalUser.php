<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Support;

use App\Services\OidcClient;

/** The signed-in person, as described by their access token. */
class PortalUser
{
    public function __construct(private readonly array $claims)
    {
    }

    public static function fromSession(): ?self
    {
        $token = session('oidc.access_token');

        return $token ? new self(OidcClient::claims($token)) : null;
    }

    public function name(): string
    {
        return $this->claims['name'] ?? $this->claims['preferred_username'] ?? 'User';
    }

    public function username(): ?string
    {
        return $this->claims['preferred_username'] ?? null;
    }

    public function roles(): array
    {
        return $this->claims['realm_access']['roles'] ?? [];
    }

    public function isAdmin(): bool
    {
        return in_array('fhir-admin', $this->roles(), true);
    }

    /** Staff of a provider or payer: the FHIR server honours their user/ scopes. */
    public function isStaff(): bool
    {
        return $this->isAdmin() || in_array('fhir-user', $this->roles(), true);
    }

    /** Staff of an insurance company (role fhir-insurer, which includes fhir-user). */
    public function isInsurer(): bool
    {
        return in_array('fhir-insurer', $this->roles(), true);
    }

    /** May add, edit, enable/disable and delete records: insurance company staff and platform administrators. */
    public function canManage(): bool
    {
        return $this->isAdmin() || $this->isInsurer();
    }

    /**
     * The insurance company this user works for (Keycloak user attribute "insurer"): either "Organization/{id}"
     * or a FHIR identifier "system|value". Resolved to an Organization by RecordManager::insurerRef().
     */
    public function insurerClaim(): ?string
    {
        $value = $this->claims['insurer'] ?? null;

        return is_string($value) && $value !== '' ? $value : null;
    }

    /** The Patient id of a patient signing in for their own records (SMART "patient" claim). */
    public function patientId(): ?string
    {
        return $this->claims['patient'] ?? null;
    }

    public function isPatient(): bool
    {
        return ! $this->isStaff() && $this->patientId() !== null;
    }

    public function scopes(): array
    {
        return array_values(array_filter(explode(' ', $this->claims['scope'] ?? '')));
    }
}
