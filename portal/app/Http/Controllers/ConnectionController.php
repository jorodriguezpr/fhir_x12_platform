<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Platform\KeycloakAdmin;
use App\Platform\PlatformSettings;
use App\Platform\SettingsException;
use App\Services\FhirClient;
use App\Services\FhirException;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;
use RuntimeException;

/**
 * Administration → Connections: the FHIR server's own database and the payer database (applied when the FHIR server
 * restarts), and rotation of the Keycloak client secrets (applied at once).
 */
class ConnectionController extends Controller
{
    public const DATABASES = [
        'fhirDatabase' => ['FHIR database', 'db.fhir.password', 'The FHIR store itself (HL7FHIR). A wrong value stops the FHIR server from starting: test before restarting.'],
        'payerDatabase' => ['Payer database', 'db.payer.password', 'Read by "Load the payer database" (Elegibility).'],
    ];

    /** client => [label, platform secret, who uses it, applied how] */
    public const CLIENTS = [
        'fhir-portal' => ['Portal sign-in', 'keycloak.client.fhir-portal', 'this portal', 'at once'],
        'x12-gateway' => ['X12 gateway', 'keycloak.client.x12-gateway', 'the X12 gateway', 'at its next token request'],
        'fhir-system' => ['System access (fhir-system)', 'keycloak.client.fhir-system', 'scripts and other systems (for example the sample data loader)', 'by you: the new secret is shown once'],
        KeycloakAdmin::CLIENT => ['Platform administration', KeycloakAdmin::SECRET, 'these Administration pages', 'at once'],
    ];

    private function settings(): PlatformSettings
    {
        return PlatformSettings::fromConfig() ?? abort(404, 'The platform folder is not set up (PLATFORM_HOME).');
    }

    private static function user(): string
    {
        return PortalUser::fromSession()?->username() ?? 'administrator';
    }

    public function index(): View
    {
        $settings = PlatformSettings::fromConfig();
        if ($settings === null) {
            return view('admin.platform-missing');
        }
        $databases = [];
        foreach (self::DATABASES as $key => [$label, $secret, $help]) {
            $c = $settings->get("connections.{$key}");
            $databases[$key] = ['label' => $label, 'help' => $help, 'managed' => is_array($c),
                'c' => (is_array($c) ? $c : []) + ['server' => 'localhost', 'port' => 1433, 'database' => $key === 'fhirDatabase' ? 'HL7FHIR' : 'Elegibility',
                    'encrypt' => true, 'trustServerCertificate' => false, 'username' => ''],
                'password' => $settings->secretInfo($secret)];
        }
        $clients = [];
        foreach (self::CLIENTS as $id => [$label, $secret, $users, $applied]) {
            $clients[$id] = ['label' => $label, 'users' => $users, 'applied' => $applied, 'last' => $settings->secretInfo($secret)];
        }
        $status = $settings->home()->readJson('status/fhir-server.json');

        return view('admin.connections', ['databases' => $databases, 'clients' => $clients,
            'keycloak' => (new KeycloakAdmin($settings))->configured(), 'shown' => session('client_secret'),
            'restart' => $status !== null && (int) ($status['settingsRevision'] ?? 0) < (int) $settings->get('revision')]);
    }

    public function saveDatabase(Request $request, string $which): RedirectResponse
    {
        abort_unless(isset(self::DATABASES[$which]), 404);
        [$label, $secret] = self::DATABASES[$which];
        $settings = $this->settings();
        $data = $request->validate([
            'server' => ['required', 'string', 'max:200'], 'port' => ['nullable', 'integer'], 'database' => ['required', 'string', 'max:128'],
            'encrypt' => ['nullable', 'boolean'], 'trust_server_certificate' => ['nullable', 'boolean'],
            'username' => ['required', 'string', 'max:128'],
            'password' => [$settings->hasSecret($secret) ? 'nullable' : 'required', 'string', 'max:200'],
        ]);
        $c = ['server' => trim($data['server']), 'port' => isset($data['port']) ? (int) $data['port'] : null, 'database' => trim($data['database']),
            'encrypt' => (bool) ($data['encrypt'] ?? false), 'trustServerCertificate' => (bool) ($data['trust_server_certificate'] ?? false),
            'username' => trim($data['username'])];
        try {
            if (! empty($data['password'])) {
                $settings->setSecret($secret, $data['password'], self::user());
            }
            $settings->save(['connections' => [$which => $c]], self::user(), "{$label} connection");
        } catch (SettingsException $e) {
            $errors = [];
            foreach ($e->errors as $k => $m) {
                $errors[str_replace("connections.{$which}.", '', $k)] = $m;
            }

            return back()->withInput()->withErrors($errors);
        }

        return redirect()->route('admin.connections')->with('status', "{$label} saved. Test it, then restart the FHIR server to use it.");
    }

    public function removeDatabase(string $which): RedirectResponse
    {
        abort_unless(isset(self::DATABASES[$which]), 404);
        [$label, $secret] = self::DATABASES[$which];
        $settings = $this->settings();
        $settings->save(['connections' => [$which => null]], self::user(), "{$label} connection no longer managed here");
        $settings->setSecret($secret, null, self::user());

        return redirect()->route('admin.connections')->with('status', "{$label}: the FHIR server uses its configuration file again after its next restart.");
    }

    public function testDatabase(FhirClient $fhir, string $which): RedirectResponse
    {
        abort_unless(isset(self::DATABASES[$which]), 404);
        try {
            $out = $fhir->serverOperation('$platform-connection-test', [['name' => 'connection', 'valueString' => $which]]);
        } catch (FhirException $e) {
            return back()->withErrors(['test' => $e->getMessage()]);
        }
        $r = [];
        foreach ($out['parameter'] ?? [] as $p) {
            $r[$p['name']] = $p['valueBoolean'] ?? $p['valueString'] ?? null;
        }
        $label = self::DATABASES[$which][0];

        return ($r['ok'] ?? false)
            ? back()->with('status', "{$label}: {$r['message']} ({$r['server']}).")
            : back()->withErrors(['test' => "{$label}: ".($r['message'] ?? 'failed')]);
    }

    public function rotate(string $client): RedirectResponse
    {
        abort_unless(isset(self::CLIENTS[$client]), 404);
        [$label, $secretName] = self::CLIENTS[$client];
        $settings = $this->settings();
        try {
            $secret = (new KeycloakAdmin($settings))->rotateClientSecret($client);
        } catch (RuntimeException $e) {
            return back()->withErrors(['rotate' => $e->getMessage()]);
        }
        try {
            $settings->setSecret($secretName, $secret, self::user());
        } catch (\Throwable $e) {
            // Keycloak already switched: never lose the new secret
            return redirect()->route('admin.connections')->with('client_secret', ['client' => $client, 'secret' => $secret,
                'note' => 'It could not be stored ('.$e->getMessage().'): put it where '.$client.' expects it now.']);
        }
        $settings->home()->audit(self::user(), 'client secret rotated', $client);
        if ($client === 'fhir-system') {
            return redirect()->route('admin.connections')->with('client_secret', ['client' => $client, 'secret' => $secret,
                'note' => 'Give it to the scripts and systems that use fhir-system (keycloak/local-secrets.json: systemClientSecret).']);
        }

        return redirect()->route('admin.connections')->with('status', "{$label}: new secret in use ".self::CLIENTS[$client][3].'.');
    }
}
