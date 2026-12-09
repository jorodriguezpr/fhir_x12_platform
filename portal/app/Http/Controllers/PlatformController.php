<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Platform\CertificateStore;
use App\Platform\EndpointProbe;
use App\Platform\PlatformSettings;
use App\Platform\SettingsException;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;
use RuntimeException;

/**
 * Platform administration (fhir-admin role): the TLS certificate every app uses, and the settings administrators
 * maintain (addresses, TLS, CORS). Everything is kept in the shared platform folder (PLATFORM_HOME).
 */
class PlatformController extends Controller
{
    /** The apps that report their status (status/<app>.json) and whether they reload the certificate by themselves. */
    public const APPS = [
        'fhir-server' => ['FHIR server', 'fhirServer'],
        'x12-gateway' => ['X12 gateway', 'gateway'],
        'keycloak' => ['Keycloak (sign-in)', 'keycloak'],
    ];

    private function settings(): ?PlatformSettings
    {
        return PlatformSettings::fromConfig();
    }

    private static function user(): string
    {
        return PortalUser::fromSession()?->username() ?? 'administrator';
    }

    // ------------------------------------------------------------------ certificate

    public function certificate(): View
    {
        $settings = $this->settings();
        if ($settings === null) {
            return view('admin.platform-missing');
        }
        $store = new CertificateStore($settings);
        $current = $store->current();
        $all = $settings->all();
        $endpoints = [];
        foreach (['fhirServer' => 'FHIR server', 'keycloak' => 'Keycloak (sign-in)', 'gateway' => 'X12 gateway', 'portal' => 'Portal'] as $k => $label) {
            $url = $all['addresses'][$k];
            $endpoints[] = ['label' => $label] + (str_starts_with($url, 'https://')
                ? EndpointProbe::probe($url, (int) config('platform.probe_timeout', 3))
                : ['url' => $url, 'ok' => false, 'error' => 'plain HTTP (TLS off for this address)']);
        }

        return view('admin.certificate', [
            'current' => $current,
            'history' => $store->history(),
            'endpoints' => $endpoints,
            'hosts' => $settings->publicHosts(),
            'warnDays' => $all['tls']['warnDays'],
            'tls' => $all['tls']['enabled'],
            'home' => $settings->home()->root(),
        ]);
    }

    /** Upload a .pfx / .p12 (with password) or PEM files (certificate + chain, private key). */
    public function upload(Request $request): RedirectResponse
    {
        $settings = $this->settings() ?? abort(404);
        $request->validate([
            'certificate' => ['required', 'file', 'max:200'],
            'key' => ['nullable', 'file', 'max:200'],
            'password' => ['nullable', 'string', 'max:200'],
        ]);
        $data = (string) file_get_contents($request->file('certificate')->getRealPath());
        if ($request->hasFile('key')) {
            $data .= "\n".file_get_contents($request->file('key')->getRealPath());
        }
        try {
            $read = CertificateStore::read($data, $request->input('password'));
            $store = new CertificateStore($settings);
            $check = $store->check($read['leaf'], $read['chain'], $read['key']);
            if ($check['errors']) {
                return back()->withErrors(['certificate' => $check['errors']]);
            }
            $info = $store->install($read['leaf'], $read['chain'], $read['key'], self::user());
        } catch (RuntimeException $e) {
            return back()->withErrors(['certificate' => $e->getMessage()]);
        }

        return redirect()->route('admin.certificate')->with('status', self::installed($info, $check['warnings']));
    }

    /** A self-signed certificate for the current public host names (testing only). */
    public function selfSigned(): RedirectResponse
    {
        $settings = $this->settings() ?? abort(404);
        try {
            $c = CertificateStore::selfSigned($settings->publicHosts());
            $store = new CertificateStore($settings);
            $check = $store->check($c['leaf'], [], $c['key']);
            $info = $store->install($c['leaf'], [], $c['key'], self::user());
        } catch (RuntimeException $e) {
            return back()->withErrors(['certificate' => $e->getMessage()]);
        }

        return redirect()->route('admin.certificate')->with('status', self::installed($info, $check['warnings']));
    }

    public function restore(string $id): RedirectResponse
    {
        $settings = $this->settings() ?? abort(404);
        try {
            $info = (new CertificateStore($settings))->restore($id, self::user());
        } catch (RuntimeException $e) {
            return back()->withErrors(['certificate' => $e->getMessage()]);
        }

        return redirect()->route('admin.certificate')->with('status', self::installed($info, []));
    }

    private static function installed(array $info, array $warnings): string
    {
        return 'Certificate for '.implode(', ', $info['names'] ?: [$info['subject']]).' installed (valid until '
            .substr($info['notAfter'], 0, 10).'). The FHIR server and the X12 gateway switch to it within about a minute, '
            .'Keycloak within a minute.'.($warnings ? ' Note: '.implode(' ', $warnings) : '');
    }

    // ------------------------------------------------------------------ settings

    public function settingsPage(): View
    {
        $settings = $this->settings();
        if ($settings === null) {
            return view('admin.platform-missing');
        }
        $all = $settings->all();
        $apps = [];
        foreach (self::APPS as $app => [$label]) {
            $status = $settings->home()->readJson("status/{$app}.json");
            $apps[] = ['app' => $app, 'label' => $label, 'status' => $status,
                'restart' => $status !== null && (int) ($status['settingsRevision'] ?? 0) < (int) $all['revision']];
        }

        return view('admin.settings', [
            's' => $all,
            'apps' => $apps,
            'audit' => $settings->home()->auditTail(15),
            'hasCertificate' => (new CertificateStore($settings))->current() !== null,
        ]);
    }

    public function saveSettings(Request $request): RedirectResponse
    {
        $settings = $this->settings() ?? abort(404);
        $data = $request->validate([
            'addresses.portal' => ['required', 'string', 'max:300'],
            'addresses.fhirServer' => ['required', 'string', 'max:300'],
            'addresses.keycloak' => ['required', 'string', 'max:300'],
            'addresses.gateway' => ['required', 'string', 'max:300'],
            'internal.fhirServer' => ['required', 'string', 'max:300'],
            'internal.keycloak' => ['required', 'string', 'max:300'],
            'tls_enabled' => ['nullable', 'boolean'],
            'warn_days' => ['required', 'integer'],
            'cors' => ['required', 'string', 'max:4000'],
        ]);
        $tls = (bool) ($data['tls_enabled'] ?? false);
        if ($tls && (new CertificateStore($settings))->current() === null) {
            return back()->withInput()->withErrors(['tls_enabled' => 'Install a certificate first (Certificate page), then turn TLS on.']);
        }
        $origins = array_values(array_filter(array_map('trim', preg_split('/[\s,]+/', $data['cors']))));
        try {
            $saved = $settings->save([
                'addresses' => array_map('trim', $data['addresses']),
                'internal' => array_map('trim', $data['internal']),
                'tls' => ['enabled' => $tls, 'warnDays' => (int) $data['warn_days']],
                'cors' => ['allowedOrigins' => $origins],
            ], self::user(), 'addresses, TLS and CORS');
        } catch (SettingsException $e) {
            return back()->withInput()->withErrors($e->errors);
        }

        return redirect()->route('admin.settings')->with('status', "Settings saved (revision {$saved['revision']}). "
            .'Restart the FHIR server, the X12 gateway and Keycloak to apply them; the portal applies them now.');
    }
}
