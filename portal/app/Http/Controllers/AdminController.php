<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Platform\CertificateStore;
use App\Platform\PlatformSettings;
use App\Services\FhirClient;
use App\Services\FhirException;
use App\Support\EligibilityFeeds;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Http;
use Illuminate\View\View;

/** Platform administration (fhir-admin role). */
class AdminController extends Controller
{
    public function index(FhirClient $fhir): View
    {
        $metadata = Http::timeout(10)->accept('application/fhir+json')->get(config('fhir.base_url').'/metadata', ['_elements' => 'software,fhirVersion,implementation'])->json();
        $smart = Http::timeout(10)->acceptJson()->get(config('fhir.base_url').'/.well-known/smart-configuration')->json();

        $feeds = ['sources' => [], 'runs' => []];
        $feedError = null;
        try {
            $feeds = EligibilityFeeds::fromParameters($fhir->serverOperation('$eligibility-feed-status'));
        } catch (FhirException $e) {
            $feedError = 'The eligibility feed status could not be read: '.$e->getMessage();
        }

        // certificate expiry warning (platform folder)
        $certificate = null;
        $platform = PlatformSettings::fromConfig();
        if ($platform !== null) {
            try {
                $current = (new CertificateStore($platform))->current();
                if ($current !== null && $current['daysLeft'] < (int) $platform->get('tls.warnDays', 30)) {
                    $certificate = $current;
                }
            } catch (\RuntimeException $e) {
                report($e);
            }
        }

        return view('admin.index', ['metadata' => $metadata, 'smart' => $smart, 'result' => session('import_result'),
            'feeds' => $feeds, 'feedError' => $feedError, 'expiring' => $certificate]);
    }

    /** Starts a sync of one eligibility feed now; it runs on the FHIR server, the page shows the result when done. */
    public function runFeed(FhirClient $fhir, string $source): RedirectResponse
    {
        $out = $fhir->serverOperation('$eligibility-feed-run', [
            ['name' => 'source', 'valueString' => $source],
            ['name' => 'requestedBy', 'valueString' => PortalUser::fromSession()?->username() ?? 'administrator'],
        ]);
        $started = false;
        foreach ($out['parameter'] ?? [] as $p) {
            if ($p['name'] === 'started') {
                $started = (bool) ($p['valueBoolean'] ?? false);
            }
        }

        return redirect()->route('admin.index')->with('status', $started
            ? "Sync of {$source} started. Refresh this page in a moment to see the result."
            : "A sync of {$source} is already running or waiting to run.");
    }

    /** Sets when a feed runs by itself: manual only, a fixed interval, or daily at a time. */
    public function scheduleFeed(Request $request, FhirClient $fhir, string $source): RedirectResponse
    {
        $data = $request->validate([
            'choice' => ['required', 'in:'.implode(',', array_keys(EligibilityFeeds::LABELS))],
            'time' => ['nullable', 'date_format:H:i'],
        ]);
        $cron = EligibilityFeeds::cron($data['choice'], $data['time'] ?? null);
        if ($cron === null) {
            return back()->withErrors(['time' => 'Choose the time of day for a daily sync.']);
        }
        try {
            // FHIR JSON has no empty strings: "manual only" is the schedule parameter left out
            $parameters = [['name' => 'source', 'valueString' => $source]];
            if ($cron !== '') {
                $parameters[] = ['name' => 'schedule', 'valueString' => $cron];
            }
            $fhir->serverOperation('$eligibility-feed-schedule', $parameters);
        } catch (FhirException $e) {
            return back()->withErrors(['schedule' => 'The schedule was not saved: '.$e->getMessage()]);
        }
        $label = EligibilityFeeds::describe($cron)['label'];

        return redirect()->route('admin.index')->with('status', "Schedule of {$source}: {$label}.");
    }

    /**
     * POST [base]/$import-payer-data: adds payer-database records that are not in the FHIR store yet. Records
     * already there are left as they are (they are maintained in the portal), so it is safe to repeat.
     */
    public function import(FhirClient $fhir): RedirectResponse
    {
        $out = $fhir->serverOperation('$import-payer-data');
        $result = ['types' => [], 'created' => 0, 'existing' => 0];
        foreach ($out['parameter'] ?? [] as $p) {
            if ($p['name'] === 'imported') {
                $result['types'][$p['part'][0]['valueString']] = $p['part'][1]['valueInteger'];
            } elseif (in_array($p['name'], ['created', 'existing'], true)) {
                $result[$p['name']] = $p['valueInteger'];
            }
        }

        return redirect()->route('admin.index')->with('import_result', $result)->with('status', 'Payer data imported.');
    }
}
