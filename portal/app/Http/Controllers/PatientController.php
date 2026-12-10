<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\RecordManager;
use App\Support\Fhir;
use App\Support\FhirForm;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;

class PatientController extends Controller
{
    public function index(Request $request, FhirClient $fhir): View
    {
        $q = trim((string) $request->query('q', ''));
        $params = ['_count' => 50, '_sort' => 'family'];
        if ($q !== '') {
            // a single word with a digit (member or record number) is an identifier search, anything else a name search
            $looksLikeIdentifier = preg_match('/^[\w\-]+$/', $q) && preg_match('/\d/', $q);
            if ($looksLikeIdentifier) {
                $params['identifier'] = $q;
            } else {
                $params['name'] = $q;
            }
        }
        $bundle = $fhir->search('Patient', $params);
        $patients = FhirClient::resources($bundle, 'Patient');
        $total = $bundle['total'] ?? null;

        // a member ID is on the coverage (Coverage.subscriberId), not on the patient: add the coverages' beneficiaries
        if (isset($params['identifier'])) {
            $coverages = $fhir->search('Coverage', ['subscriber-id' => $q, '_include' => 'Coverage:beneficiary', '_count' => 50]);
            $known = array_column($patients, 'id');
            foreach (FhirClient::resources($coverages, 'Patient', true) as $p) {
                if (! in_array($p['id'], $known, true)) {
                    $patients[] = $p;
                    $known[] = $p['id'];
                }
            }
            $total = count($patients);
        }

        return view('patients.index', ['patients' => $patients, 'q' => $q, 'total' => $total]);
    }

    /** Identifier system for the record number entered in the portal. */
    public const RECORD_NUMBER = 'urn:fhir-portal:patient';

    /** Identifier system for the contract number (contractNo) entered in the portal. */
    public const CONTRACT_NUMBER = 'urn:fhir-portal:contract';

    /** Label of each identifier system shown on the patient page. */
    public const IDENTIFIER_LABELS = [
        self::RECORD_NUMBER => 'Record number',
        self::CONTRACT_NUMBER => 'Contract number',
        'urn:payerdb:patient' => 'Payer database ID',
    ];

    public function show(string $id, FhirClient $fhir, RecordManager $records): View
    {
        $user = PortalUser::fromSession();
        if ($user->isPatient() && $user->patientId() !== $id) {
            abort(403, 'You can only see your own records.');
        }

        $patient = $fhir->read('Patient', $id);
        $coverages = $fhir->search('Coverage', ['beneficiary' => 'Patient/'.$id, '_include' => 'Coverage:payor', '_count' => 50]);
        $claims = $fhir->search('Claim', ['patient' => 'Patient/'.$id, '_sort' => '-created', '_count' => 50]);
        $responses = $fhir->search('ClaimResponse', ['patient' => 'Patient/'.$id, '_count' => 100]);
        $eligibility = $fhir->search('CoverageEligibilityResponse', ['patient' => 'Patient/'.$id, '_sort' => '-created', '_count' => 10]);

        $byClaim = [];
        foreach (FhirClient::resources($responses) as $r) {
            $byClaim[$r['request']['reference'] ?? ''] ??= $r;
        }

        return view('patients.show', [
            'patient' => $patient,
            'coverages' => FhirClient::resources($coverages, 'Coverage'),
            'payors' => FhirClient::included($coverages),
            'claims' => FhirClient::resources($claims, 'Claim'),
            'responsesByClaim' => $byClaim,
            'eligibility' => FhirClient::resources($eligibility),
            'manage' => $records->panel($patient),
        ]);
    }

    public function create(): View
    {
        return view('patients.form', ['patient' => null]);
    }

    public function store(Request $request, FhirClient $fhir, RecordManager $records): RedirectResponse
    {
        // insurer staff: the created-by tag makes the new patient one of the insurer's members at once
        $patient = $records->tagCreatedBy($this->fill(['resourceType' => 'Patient', 'active' => true], $this->validated($request)));
        $created = $fhir->create($patient);

        return redirect()->route('patients.show', $created['id'])->with('status', 'Patient '.Fhir::name($created).' added.');
    }

    public function edit(string $id, FhirClient $fhir): View
    {
        return view('patients.form', ['patient' => $fhir->read('Patient', $id)]);
    }

    public function update(Request $request, string $id, FhirClient $fhir): RedirectResponse
    {
        $patient = $this->fill($fhir->read('Patient', $id), $this->validated($request));
        $fhir->update($patient);

        return redirect()->route('patients.show', $id)->with('status', 'Patient '.Fhir::name($patient).' saved.');
    }

    private function validated(Request $request): array
    {
        return $request->validate([
            'given' => ['required', 'string', 'max:100'],
            'family' => ['required', 'string', 'max:100'],
            'birth_date' => ['required', 'date', 'before_or_equal:today'],
            'gender' => ['required', 'in:male,female,other,unknown'],
            'record_number' => ['nullable', 'string', 'max:64', 'regex:/^[\w\-.]+$/'],
            'contract_number' => ['nullable', 'string', 'max:64', 'regex:/^[\w\-.]+$/'],
        ] + FhirForm::contactRules());
    }

    private function fill(array $patient, array $data): array
    {
        $patient = FhirForm::withName($patient, $data);
        $patient['birthDate'] = $data['birth_date'];
        $patient['gender'] = $data['gender'];
        $patient = FhirForm::withTelecom($patient, $data['phone'] ?? null, $data['email'] ?? null);
        $patient = FhirForm::withAddress($patient, $data);

        $patient = FhirForm::withIdentifier($patient, self::RECORD_NUMBER, $data['record_number'] ?? null);

        return FhirForm::withIdentifier($patient, self::CONTRACT_NUMBER, $data['contract_number'] ?? null);
    }
}
