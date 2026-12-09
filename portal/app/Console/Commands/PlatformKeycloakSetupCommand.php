<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Console\Commands;

use App\Platform\KeycloakAdmin;
use App\Platform\PlatformSettings;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\Http;

/**
 * Once per installation: creates (or repairs) the Keycloak client the Administration pages use for X12 partner
 * accounts and client secret rotation, and stores its secret encrypted in the platform folder.
 *
 *   php artisan platform:keycloak-setup --admin-user=admin        (asks for the Keycloak administrator password,
 *                                                                  or KEYCLOAK_ADMIN_PASSWORD)
 *
 * The client (fhir-platform-admin) is confidential, has only a service account, and gets only these roles of the
 * platform realm: view/query/manage users, view/query/manage clients, view realm. The administrator password is
 * used once and not stored.
 */
class PlatformKeycloakSetupCommand extends Command
{
    protected $signature = 'platform:keycloak-setup
        {--admin-user=admin : Keycloak administrator (master realm)}
        {--user=command line : name recorded in the change log}';

    protected $description = 'Creates the Keycloak client the portal uses to manage X12 partners and rotate client secrets';

    public function handle(): int
    {
        $settings = PlatformSettings::fromConfig();
        if ($settings === null) {
            $this->error('PLATFORM_HOME is not set in .env.');

            return self::FAILURE;
        }
        $base = rtrim((string) $settings->get('internal.keycloak'), '/');
        $realm = (string) $settings->get('realm', 'fhir');
        $password = getenv('KEYCLOAK_ADMIN_PASSWORD') ?: ($this->input->isInteractive() ? (string) $this->secret('Keycloak administrator password') : '');
        if ($password === '') {
            $this->error('No password (prompt or KEYCLOAK_ADMIN_PASSWORD).');

            return self::FAILURE;
        }
        $login = Http::asForm()->timeout(15)->post("{$base}/realms/master/protocol/openid-connect/token",
            ['grant_type' => 'password', 'client_id' => 'admin-cli', 'username' => (string) $this->option('admin-user'), 'password' => $password]);
        if (! $login->ok()) {
            $this->error('Keycloak refused the administrator sign-in ('.$login->status().').');

            return self::FAILURE;
        }
        $api = Http::withToken((string) $login->json('access_token'))->acceptJson()->timeout(15)->baseUrl("{$base}/admin/realms/{$realm}");

        $client = $api->get('clients', ['clientId' => KeycloakAdmin::CLIENT])->json()[0] ?? null;
        if ($client === null) {
            $r = $api->post('clients', ['clientId' => KeycloakAdmin::CLIENT, 'name' => 'Platform administration (portal)',
                'description' => 'X12 partner accounts and client secret rotation from the portal Administration pages',
                'enabled' => true, 'protocol' => 'openid-connect', 'publicClient' => false, 'serviceAccountsEnabled' => true,
                'standardFlowEnabled' => false, 'implicitFlowEnabled' => false, 'directAccessGrantsEnabled' => false]);
            if (! $r->successful()) {
                $this->error('The client could not be created: '.$r->body());

                return self::FAILURE;
            }
            $client = $api->get('clients', ['clientId' => KeycloakAdmin::CLIENT])->json()[0];
            $this->info('Client '.KeycloakAdmin::CLIENT.' created.');
        }
        // Keycloak's admin API reads the realm-management roles from resource_access in the token. This realm's
        // "roles" scope only maps realm roles, so this client gets its own client-roles mapper.
        $mappers = $api->get("clients/{$client['id']}/protocol-mappers/models")->json() ?? [];
        if (! in_array('oidc-usermodel-client-role-mapper', array_column($mappers, 'protocolMapper'), true)) {
            $mapped = $api->post("clients/{$client['id']}/protocol-mappers/models", ['name' => 'client roles', 'protocol' => 'openid-connect',
                'protocolMapper' => 'oidc-usermodel-client-role-mapper', 'config' => ['multivalued' => 'true',
                    'claim.name' => 'resource_access.${client_id}.roles', 'jsonType.label' => 'String', 'access.token.claim' => 'true',
                    'id.token.claim' => 'false', 'userinfo.token.claim' => 'false', 'introspection.token.claim' => 'true']]);
            if (! $mapped->successful()) {
                $this->error('The client-roles mapper could not be added: '.$mapped->body());

                return self::FAILURE;
            }
            $this->info('Client-roles mapper added to '.KeycloakAdmin::CLIENT.'.');
        }
        $account = $api->get("clients/{$client['id']}/service-account-user")->json();
        $rm = $api->get('clients', ['clientId' => 'realm-management'])->json()[0] ?? null;
        if (! isset($account['id'], $rm['id'])) {
            $this->error('The service account or the realm-management client was not found.');

            return self::FAILURE;
        }
        $roles = array_values(array_filter($api->get("clients/{$rm['id']}/roles")->json() ?? [],
            fn ($r) => in_array($r['name'], KeycloakAdmin::ROLES, true)));
        $assigned = $api->post("users/{$account['id']}/role-mappings/clients/{$rm['id']}", $roles);
        if (! $assigned->successful()) {
            $this->error('The roles could not be given: '.$assigned->body());

            return self::FAILURE;
        }
        if (! $api->get('roles/'.KeycloakAdmin::PARTNER_ROLE)->successful()) {
            $api->post('roles', ['name' => KeycloakAdmin::PARTNER_ROLE, 'description' => 'X12 trading partner (CAQH CORE gateway)']);
            $this->info('Realm role '.KeycloakAdmin::PARTNER_ROLE.' created.');
        }
        $secret = $api->post("clients/{$client['id']}/client-secret")->json('value');
        if (! $secret) {
            $this->error('No client secret returned.');

            return self::FAILURE;
        }
        $settings->setSecret(KeycloakAdmin::SECRET, $secret, (string) $this->option('user'));

        // prove it works
        try {
            $check = (new KeycloakAdmin(new PlatformSettings($settings->home())))->partners();
        } catch (\RuntimeException $e) {
            $this->error('The client is set up, but Keycloak still refuses it: '.$e->getMessage()
                .'. Check in the Keycloak console that '.KeycloakAdmin::CLIENT.' has the realm-management roles and a client-roles mapper.');

            return self::FAILURE;
        }
        $this->info('Done: the Administration pages can now manage X12 partners ('.count($check).' today) and rotate client secrets.');

        return self::SUCCESS;
    }
}
