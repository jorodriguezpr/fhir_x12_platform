<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Platform\PlatformSettings;
use App\Platform\SettingsException;
use App\Services\FhirClient;
use App\Services\FhirException;
use App\Support\EligibilityFeeds;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;

/**
 * Administration → Feed sources: the insurers' eligibility tables (platform settings eligibilityFeeds, passwords
 * in the encrypted secrets as feed.<name>.password). The FHIR server reads them at every run: no restart.
 */
class FeedSourceController extends Controller
{
    public const DEFAULTS = ['name' => '', 'insurer' => '', 'server' => 'localhost', 'port' => 1433, 'database' => 'EligibilityImportFeed',
        'encrypt' => true, 'trustServerCertificate' => false, 'username' => '', 'table' => 'dbo.eligibility_member',
        'maxEndPercent' => 20, 'enabled' => true];

    private function settings(): PlatformSettings
    {
        return PlatformSettings::fromConfig() ?? abort(404, 'The platform folder is not set up (PLATFORM_HOME).');
    }

    private static function user(): string
    {
        return PortalUser::fromSession()?->username() ?? 'administrator';
    }

    private static function feeds(PlatformSettings $s): array
    {
        return array_values((array) ($s->all()['eligibilityFeeds'] ?? []));
    }

    public function index(FhirClient $fhir): View
    {
        $settings = PlatformSettings::fromConfig();
        if ($settings === null) {
            return view('admin.platform-missing');
        }
        $status = ['sources' => [], 'runs' => []];
        $managed = true;
        try {
            $raw = $fhir->serverOperation('$eligibility-feed-status', [['name' => 'runs', 'valueInteger' => 1]]);
            $status = EligibilityFeeds::fromParameters($raw);
            foreach ($raw['parameter'] ?? [] as $p) {
                if ($p['name'] === 'managedOnPortal') {
                    $managed = (bool) ($p['valueBoolean'] ?? true);
                }
            }
        } catch (FhirException) {
            // the page still works without the FHIR server; only the take-over hint needs it
        }
        $feeds = array_map(fn ($f) => $f + ['passwordSet' => $settings->hasSecret('feed.'.$f['name'].'.password')], self::feeds($settings));

        return view('admin.feed-sources', [
            'feeds' => $feeds,
            'configured' => $managed ? [] : $status['sources'],
            'insurers' => $this->insurerNames($fhir),
        ]);
    }

    public function create(FhirClient $fhir): View
    {
        return view('admin.feed-source-form', ['feed' => self::DEFAULTS, 'isNew' => true, 'insurers' => $this->insurerNames($fhir),
            'passwordSet' => false]);
    }

    public function edit(FhirClient $fhir, string $name): View
    {
        $settings = $this->settings();
        $feed = collect(self::feeds($settings))->firstWhere('name', $name) ?? abort(404);

        return view('admin.feed-source-form', ['feed' => $feed + self::DEFAULTS, 'isNew' => false, 'insurers' => $this->insurerNames($fhir),
            'passwordSet' => $settings->hasSecret("feed.{$name}.password")]);
    }

    public function store(Request $request): RedirectResponse
    {
        return $this->save($request, null);
    }

    public function update(Request $request, string $name): RedirectResponse
    {
        return $this->save($request, $name);
    }

    private function save(Request $request, ?string $existing): RedirectResponse
    {
        $settings = $this->settings();
        $data = $request->validate([
            'name' => [$existing ? 'nullable' : 'required', 'string', 'max:40'],
            'insurer' => ['required', 'string', 'max:300'],
            'server' => ['required', 'string', 'max:200'],
            'port' => ['nullable', 'integer'],
            'database' => ['required', 'string', 'max:128'],
            'encrypt' => ['nullable', 'boolean'],
            'trust_server_certificate' => ['nullable', 'boolean'],
            'username' => ['required', 'string', 'max:128'],
            'password' => [$existing ? 'nullable' : 'required', 'string', 'max:200'],
            'table' => ['required', 'string', 'max:200'],
            'max_end_percent' => ['required', 'integer'],
            'enabled' => ['nullable', 'boolean'],
        ]);
        $name = $existing ?? trim((string) $data['name']);
        $feed = ['name' => $name, 'insurer' => trim($data['insurer']), 'server' => trim($data['server']),
            'port' => isset($data['port']) ? (int) $data['port'] : null, 'database' => trim($data['database']),
            'encrypt' => (bool) ($data['encrypt'] ?? false), 'trustServerCertificate' => (bool) ($data['trust_server_certificate'] ?? false),
            'username' => trim($data['username']), 'table' => trim($data['table']),
            'maxEndPercent' => (int) $data['max_end_percent'], 'enabled' => (bool) ($data['enabled'] ?? false)];

        $feeds = self::feeds($settings);
        $index = array_search($name, array_column($feeds, 'name'), true);
        if ($existing === null && $index !== false) {
            return back()->withInput()->withErrors(['name' => "There is already a feed named {$name}."]);
        }
        if ($existing !== null && $index === false) {
            abort(404);
        }
        $index === false ? $feeds[] = $feed : $feeds[$index] = $feed;
        try {
            $settings->save(['eligibilityFeeds' => $feeds], self::user(), ($existing ? 'feed source changed: ' : 'feed source added: ').$name);
        } catch (SettingsException $e) {
            $i = $index === false ? count($feeds) - 1 : $index;
            $errors = [];
            foreach ($e->errors as $key => $message) {
                $errors[str_replace(["eligibilityFeeds.{$i}.", 'maxEndPercent', 'trustServerCertificate'], ['', 'max_end_percent', 'trust_server_certificate'], $key)] = $message;
            }

            return back()->withInput()->withErrors($errors);
        }
        if (! empty($data['password'])) {
            $settings->setSecret("feed.{$name}.password", $data['password'], self::user());
        }

        return redirect()->route('admin.feeds.sources')->with('status', "Feed source {$name} saved. It applies at the next run; use Test to check the connection.");
    }

    public function toggle(string $name): RedirectResponse
    {
        $settings = $this->settings();
        $feeds = self::feeds($settings);
        $index = array_search($name, array_column($feeds, 'name'), true);
        abort_if($index === false, 404);
        $feeds[$index]['enabled'] = ! ($feeds[$index]['enabled'] ?? true);
        $settings->save(['eligibilityFeeds' => $feeds], self::user(), ($feeds[$index]['enabled'] ? 'feed source enabled: ' : 'feed source disabled: ').$name);

        return redirect()->route('admin.feeds.sources')->with('status', "Feed source {$name} ".($feeds[$index]['enabled'] ? 'enabled.' : 'disabled: it is not run until it is enabled again.'));
    }

    public function destroy(string $name): RedirectResponse
    {
        $settings = $this->settings();
        $feeds = array_values(array_filter(self::feeds($settings), fn ($f) => $f['name'] !== $name));
        $settings->save(['eligibilityFeeds' => $feeds], self::user(), 'feed source removed: '.$name);
        $settings->setSecret("feed.{$name}.password", null, self::user());

        return redirect()->route('admin.feeds.sources')->with('status', "Feed source {$name} removed. The patients and coverages it created stay in the FHIR store.");
    }

    public function test(FhirClient $fhir, string $name): RedirectResponse
    {
        try {
            $out = $fhir->serverOperation('$eligibility-feed-test', [['name' => 'source', 'valueString' => $name]]);
        } catch (FhirException $e) {
            return back()->withErrors(['test' => "Test of {$name}: ".$e->getMessage()]);
        }
        $r = [];
        foreach ($out['parameter'] ?? [] as $p) {
            $r[$p['name']] = $p['valueBoolean'] ?? $p['valueInteger'] ?? $p['valueString'] ?? null;
        }
        if (! ($r['ok'] ?? false)) {
            return back()->withErrors(['test' => "Test of {$name}: ".($r['message'] ?? 'failed')]);
        }

        return back()->with('status', "Test of {$name}: {$r['message']}. {$r['rows']} rows; insurance company {$r['insurer']}.");
    }

    /** Takes over the sources still defined in the FHIR server's configuration file (passwords are entered here). */
    public function takeOver(FhirClient $fhir): RedirectResponse
    {
        $settings = $this->settings();
        $status = EligibilityFeeds::fromParameters($fhir->serverOperation('$eligibility-feed-status', [['name' => 'runs', 'valueInteger' => 1]]));
        $feeds = self::feeds($settings);
        foreach ($status['sources'] as $s) {
            if (in_array($s['name'] ?? '', array_column($feeds, 'name'), true)) {
                continue;
            }
            $feeds[] = ['name' => $s['name'], 'insurer' => $s['insurer'] ?? '', 'username' => $s['username'] ?? '',
                'table' => $s['table'] ?? 'dbo.eligibility_member', 'maxEndPercent' => (int) ($s['maxEndPercent'] ?? 20),
                'enabled' => (bool) ($s['enabled'] ?? true)] + PlatformSettings::parseSqlServerUrl((string) ($s['url'] ?? ''));
        }
        try {
            $settings->save(['eligibilityFeeds' => $feeds], self::user(), 'feed sources taken over from the FHIR server configuration');
        } catch (SettingsException $e) {
            return back()->withErrors(['takeover' => 'The configured sources could not be taken over: '.implode(' ', $e->errors)]);
        }

        return redirect()->route('admin.feeds.sources')->with('status', 'The sources are now managed here. Enter each password (Edit), then Test.');
    }

    /** Insurance companies for the form: value Organization/<id> => name. */
    private function insurerNames(FhirClient $fhir): array
    {
        try {
            $orgs = FhirClient::resources($fhir->search('Organization', ['type' => 'ins', '_count' => 200, '_sort' => 'name']), 'Organization');
        } catch (FhirException) {
            return [];
        }
        $out = [];
        foreach ($orgs as $o) {
            $out['Organization/'.$o['id']] = $o['name'] ?? $o['id'];
        }

        return $out;
    }
}
