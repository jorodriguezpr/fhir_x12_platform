<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\RecordManager;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;

/** Eligibility checks: CoverageEligibilityRequest/$submit, answered with a CoverageEligibilityResponse. */
class EligibilityController extends Controller
{
    /** What the search box can look for. */
    public const SEARCH_BY = [
        'any' => 'Any: name, member ID, contract or record number',
        'name' => 'Patient name',
        'member' => 'Member ID (subscriber ID)',
        'contract' => 'Contract number',
        'record' => 'Record number',
    ];

    /** At most this many matching patients are searched for eligibility checks. */
    public const MAX_PATIENTS = 100;

    public function index(Request $request, FhirClient $fhir): View
    {
        $data = $request->validate([
            // no "," "|" "$" or "\": they have a meaning in FHIR search values
            'q' => ['nullable', 'string', 'max:64', 'regex:/^[\pL\pM\pN _.\'\-]+$/u'],
            'by' => ['nullable', 'in:'.implode(',', array_keys(self::SEARCH_BY))],
        ], ['q.regex' => 'Use only letters, digits, spaces, dots, apostrophes, dashes and underscores.']);
        $q = trim((string) ($data['q'] ?? ''));
        $by = $data['by'] ?? 'any';

        $responses = [];
        $included = [];
        $tooMany = false;
        $searched = $q !== '';
        if ($searched) {
            [$patientRefs, $tooMany] = $this->matchingPatients($fhir, $by, $q);
        }
        if (! $searched || $patientRefs) {
            $params = ['_sort' => '-created', '_count' => 50,
                '_include' => ['CoverageEligibilityResponse:patient', 'CoverageEligibilityResponse:insurer']];
            if ($searched) {
                $params['patient'] = implode(',', $patientRefs);
            }
            $bundle = $fhir->search('CoverageEligibilityResponse', $params);
            $responses = FhirClient::resources($bundle, 'CoverageEligibilityResponse');
            $included = FhirClient::included($bundle);
        }

        return view('eligibility.index', [
            'responses' => $responses,
            'included' => $included,
            'memberIds' => $this->memberIds($fhir, $responses),
            'q' => $q,
            'by' => $by,
            'tooMany' => $tooMany,
        ]);
    }

    /**
     * "Patient/id" references of the patients the search value matches, and whether there were more than
     * MAX_PATIENTS. Member IDs live on the coverage (Coverage.subscriberId, searched with the server's
     * subscriber-id parameter); the patient is the coverage's beneficiary.
     */
    private function matchingPatients(FhirClient $fhir, string $by, string $q): array
    {
        $refs = [];
        $more = false;
        $limit = self::MAX_PATIENTS;
        $any = $by === 'any';

        $systems = array_merge(
            $any || $by === 'contract' ? [PatientController::CONTRACT_NUMBER] : [],
            $any || $by === 'record' ? [PatientController::RECORD_NUMBER] : [],
        );
        if ($systems) {
            $patients = $fhir->search('Patient', ['identifier' => implode(',', array_map(fn ($s) => $s.'|'.$q, $systems)),
                '_elements' => 'id', '_count' => $limit + 1]);
            foreach (FhirClient::resources($patients, 'Patient') as $p) {
                $refs['Patient/'.$p['id']] = true;
            }
        }
        if ($any || $by === 'name') {
            $patients = $fhir->search('Patient', ['name' => $q, '_elements' => 'id', '_count' => $limit + 1]);
            foreach (FhirClient::resources($patients, 'Patient') as $p) {
                $refs['Patient/'.$p['id']] = true;
            }
        }
        if ($any || $by === 'member') {
            $coverages = $fhir->search('Coverage', ['subscriber-id' => $q, '_elements' => 'beneficiary', '_count' => $limit + 1]);
            foreach (FhirClient::resources($coverages, 'Coverage') as $c) {
                if ($ref = $c['beneficiary']['reference'] ?? null) {
                    $refs[$ref] = true;
                }
            }
        }

        $refs = array_keys($refs);
        if (count($refs) > $limit) {
            $more = true;
            $refs = array_slice($refs, 0, $limit);
        }

        return [$refs, $more];
    }

    /** Member ID of each coverage the eligibility checks refer to, by "Coverage/id" (one search). */
    private function memberIds(FhirClient $fhir, array $responses): array
    {
        $ids = [];
        foreach ($responses as $r) {
            foreach ($r['insurance'] ?? [] as $ins) {
                $ref = $ins['coverage']['reference'] ?? '';
                if (str_starts_with($ref, 'Coverage/')) {
                    $ids[substr($ref, 9)] = true;
                }
            }
        }
        if (! $ids) {
            return [];
        }
        $out = [];
        $bundle = $fhir->search('Coverage', ['_id' => implode(',', array_keys($ids)), '_elements' => 'subscriberId', '_count' => count($ids)]);
        foreach (FhirClient::resources($bundle, 'Coverage') as $c) {
            $out['Coverage/'.$c['id']] = $c['subscriberId'] ?? null;
        }

        return $out;
    }

    public function create(Request $request, FhirClient $fhir): View
    {
        $patientId = $request->query('patient');
        $patient = $patientId ? $fhir->read('Patient', $patientId) : null;
        $coverages = [];
        $insurers = app(RecordManager::class)->insurerChoices(
            FhirClient::resources($fhir->search('Organization', ['type' => 'ins', '_count' => 100, '_sort' => 'name']), 'Organization'));
        if ($patient) {
            $coverages = FhirClient::resources($fhir->search('Coverage', ['beneficiary' => 'Patient/'.$patientId, '_count' => 50]), 'Coverage');
        }

        return view('eligibility.create', compact('patient', 'coverages', 'insurers'));
    }

    public function store(Request $request, FhirClient $fhir): RedirectResponse
    {
        $data = $request->validate([
            'patient' => ['required', 'string', 'max:64'],
            'insurer' => ['required', 'string', 'max:64'],
            'service_date' => ['required', 'date'],
            'coverage' => ['nullable', 'string', 'max:64'],
            'purpose' => ['required', 'array', 'min:1'],
            'purpose.*' => ['in:validation,benefits,discovery,auth-requirements'],
        ]);

        $resource = [
            'resourceType' => 'CoverageEligibilityRequest',
            'status' => 'active',
            'purpose' => array_values($data['purpose']),
            'patient' => ['reference' => 'Patient/'.$data['patient']],
            'servicedDate' => $data['service_date'],
            'created' => now()->toIso8601String(),
            'insurer' => ['reference' => 'Organization/'.$data['insurer']],
        ];
        if (! empty($data['coverage'])) {
            $resource['insurance'] = [['focal' => true, 'coverage' => ['reference' => 'Coverage/'.$data['coverage']]]];
        }

        $response = $fhir->submit('CoverageEligibilityRequest', $resource);

        return redirect()->route('eligibility.show', $response['id'])->with('status', 'Eligibility checked.');
    }

    public function show(string $id, FhirClient $fhir, RecordManager $records): View
    {
        $response = $fhir->read('CoverageEligibilityResponse', $id);
        $patient = $fhir->read('Patient', \App\Support\Fhir::id($response['patient']['reference']));
        $insurer = $fhir->read('Organization', \App\Support\Fhir::id($response['insurer']['reference']));
        $coverages = [];
        foreach ($response['insurance'] ?? [] as $ins) {
            $ref = $ins['coverage']['reference'] ?? null;
            if ($ref) {
                $coverages[$ref] = $fhir->read('Coverage', \App\Support\Fhir::id($ref));
            }
        }

        $manage = $records->panel($response);

        return view('eligibility.show', compact('response', 'patient', 'insurer', 'coverages', 'manage'));
    }
}
