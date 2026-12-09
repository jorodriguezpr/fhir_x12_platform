<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use Illuminate\Support\Facades\Http;
use Illuminate\View\View;

/** About this platform: version, developer, license, components and credits. Open to everyone. */
class AboutController extends Controller
{
    public function __invoke(): View
    {
        // The FHIR server's own software and FHIR version (public /metadata); the page works without it.
        $fhir = cache()->remember('about.fhir-metadata', 300, function () {
            try {
                $r = Http::timeout(3)->accept('application/fhir+json')
                    ->get(config('fhir.base_url').'/metadata', ['_elements' => 'software,fhirVersion']);
                $m = $r->ok() ? $r->json() : null;
                if (($m['resourceType'] ?? null) !== 'CapabilityStatement') {
                    return null;
                }

                return ['software' => trim(($m['software']['name'] ?? '').' '.($m['software']['version'] ?? '')), 'fhirVersion' => $m['fhirVersion'] ?? null];
            } catch (\Throwable) {
                return null;
            }
        });

        return view('about', [
            'version' => config('platform.version'),
            'developer' => config('platform.developer'),
            'fhir' => $fhir,
            'laravel' => app()->version(),
            'php' => PHP_VERSION,
        ]);
    }
}
