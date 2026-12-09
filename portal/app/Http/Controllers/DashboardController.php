<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\View\View;

class DashboardController extends Controller
{
    public function __invoke(FhirClient $fhir): View|RedirectResponse
    {
        $user = PortalUser::fromSession();
        if ($user->isPatient()) {
            return redirect()->route('patients.show', $user->patientId());
        }
        if (! $user->isStaff()) {
            return view('auth.no-access');
        }

        $counts = [];
        foreach (['Patient' => 'Patients', 'Coverage' => 'Coverages', 'Claim' => 'Claims', 'ClaimResponse' => 'Claim responses',
            'CoverageEligibilityResponse' => 'Eligibility checks', 'PaymentReconciliation' => 'Payments received'] as $type => $label) {
            $counts[$label] = $fhir->count($type);
        }

        $claims = $fhir->search('Claim', ['_sort' => '-_lastUpdated', '_count' => 8, '_include' => 'Claim:patient']);
        $responses = $fhir->search('ClaimResponse', ['_sort' => '-_lastUpdated', '_count' => 50]);
        $byClaim = [];
        foreach (FhirClient::resources($responses) as $r) {
            $byClaim[$r['request']['reference'] ?? ''] ??= $r;
        }

        return view('dashboard', [
            'counts' => $counts,
            'claims' => FhirClient::resources($claims, 'Claim'),
            'included' => FhirClient::included($claims),
            'responsesByClaim' => $byClaim,
        ]);
    }
}
