<?php
// Based on the Laravel application skeleton (MIT, Copyright (c) Taylor Otwell).
// Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net; changes under Apache-2.0
// SPDX-License-Identifier: Apache-2.0 AND MIT

namespace App\Providers;

use App\Platform\PlatformSettings;
use App\Services\FhirClient;
use App\Services\OidcClient;
use App\Support\PortalUser;
use Illuminate\Support\Facades\View;
use Illuminate\Support\ServiceProvider;

class AppServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        $this->applyPlatformSettings();
        $this->app->singleton(OidcClient::class, fn () => new OidcClient(config('fhir.oidc')));

        // A FHIR client that carries the signed-in user's access token
        $this->app->scoped(FhirClient::class, fn () => new FhirClient(
            config('fhir.base_url'),
            session('oidc.access_token'),
            config('fhir.timeout'),
        ));
    }

    /**
     * With a platform folder (PLATFORM_HOME), the addresses come from its settings.json, the same file the FHIR
     * server, the X12 gateway and Keycloak read: the portal's public address, Keycloak's public address (issuer,
     * browser sign-in) and the internal addresses this portal uses on the server.
     */
    private function applyPlatformSettings(): void
    {
        try {
            $settings = PlatformSettings::fromConfig();
            if ($settings === null || ! is_file($settings->home()->path('settings.json'))) {
                return;
            }
            $s = $settings->all();
            $realm = $s['realm'];
            $portal = rtrim($s['addresses']['portal'], '/');
            config([
                'app.url' => $portal,
                'fhir.base_url' => rtrim($s['internal']['fhirServer'], '/'),
                'fhir.oidc.issuer' => rtrim($s['addresses']['keycloak'], '/').'/realms/'.$realm,
                'fhir.oidc.discovery_base' => rtrim($s['internal']['keycloak'], '/').'/realms/'.$realm,
                'fhir.oidc.redirect_uri' => $portal.'/auth/callback',
            ]);
            // a client secret rotated on Administration → Connections applies at once
            $rotated = $settings->secret('keycloak.client.fhir-portal');
            if ($rotated !== null) {
                config(['fhir.oidc.client_secret' => $rotated]);
            }
        } catch (\Throwable $e) {
            // a damaged settings file must not take the portal down: keep .env and report it
            report($e);
        }
    }

    public function boot(): void
    {
        View::composer('*', function ($view) {
            $view->with('portalUser', PortalUser::fromSession());
        });
    }
}
