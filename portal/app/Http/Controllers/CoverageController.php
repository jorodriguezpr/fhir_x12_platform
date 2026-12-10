<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\RecordManager;
use App\Support\Fhir;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;

/** A patient's insurance policies (FHIR Coverage), maintained by insurance company staff and administrators. */
class CoverageController extends Controller
{
    public const PLAN_TYPES = ['PPO' => 'Preferred Provider Organization', 'HMO' => 'Health Maintenance Organization',
        'EPO' => 'Exclusive Provider Organization', 'POS' => 'Point of Service', 'HDHP' => 'High Deductible Health Plan',
        'DENTAL' => 'Dental plan', 'VISION' => 'Vision plan'];

    public const RELATIONSHIPS = ['self' => 'Self', 'spouse' => 'Spouse', 'child' => 'Child', 'other' => 'Other'];

    private const COPAY_TYPE = 'http://terminology.hl7.org/CodeSystem/coverage-copay-type';

    public function create(Request $request, FhirClient $fhir, RecordManager $records): View
    {
        $patient = $fhir->read('Patient', (string) $request->query('patient'));

        return view('coverages.form', [
            'coverage' => null, 'patient' => $patient, 'insurers' => $this->insurers($fhir),
            'defaultPayor' => Fhir::id($records->insurerRef()), 'manage' => null,
        ]);
    }

    public function store(Request $request, FhirClient $fhir): RedirectResponse
    {
        $data = $this->validated($request);
        $patientRef = 'Patient/'.$data['patient'];
        $fhir->read('Patient', $data['patient']); // must exist
        $coverage = $this->fill(['resourceType' => 'Coverage', 'status' => 'active', 'beneficiary' => ['reference' => $patientRef]], $data);
        $created = $fhir->create($coverage);

        return redirect()->route('patients.show', $data['patient'])->with('status', 'Coverage '.($created['subscriberId'] ?? '').' added.');
    }

    public function edit(string $id, FhirClient $fhir, RecordManager $records): View
    {
        $coverage = $fhir->read('Coverage', $id);
        $patient = $fhir->read('Patient', (string) Fhir::id($coverage['beneficiary']['reference'] ?? ''));

        return view('coverages.form', [
            'coverage' => $coverage, 'patient' => $patient, 'insurers' => $this->insurers($fhir),
            'defaultPayor' => null, 'manage' => $records->panel($coverage),
        ]);
    }

    public function update(Request $request, string $id, FhirClient $fhir): RedirectResponse
    {
        $coverage = $fhir->read('Coverage', $id);
        $fhir->update($this->fill($coverage, $this->validated($request)));

        return redirect()->route('patients.show', (string) Fhir::id($coverage['beneficiary']['reference'] ?? ''))
            ->with('status', 'Coverage '.($coverage['subscriberId'] ?? $id).' saved.');
    }

    /** The form's values for an existing coverage. */
    public static function values(?array $c): array
    {
        $copay = null;
        $percent = null;
        foreach ($c['costToBeneficiary'] ?? [] as $i => $cost) {
            [$kind, $value] = self::costKind($cost);
            if ($kind === 'copay' && $copay === null) {
                $copay = $value;
            } elseif ($kind === 'percent' && $percent === null) {
                $percent = $value;
            }
        }
        $class = self::groupClass($c);

        return [
            'payor' => Fhir::id($c['payor'][0]['reference'] ?? null),
            'subscriber_id' => $c['subscriberId'] ?? '',
            'plan_type' => $c['type']['coding'][0]['code'] ?? '',
            'plan_name' => $class['name'] ?? '',
            'group_number' => $class['value'] ?? '',
            'relationship' => $c['relationship']['coding'][0]['code'] ?? 'self',
            'start' => $c['period']['start'] ?? '',
            'end' => $c['period']['end'] ?? '',
            'copay' => $copay,
            'copay_percent' => $percent,
            'network' => $c['network'] ?? '',
        ];
    }

    private function validated(Request $request): array
    {
        return $request->validate([
            'patient' => ['required', 'string', 'regex:/^[A-Za-z0-9\-.]{1,64}$/'],
            'payor' => ['required', 'string', 'regex:/^[A-Za-z0-9\-.]{1,64}$/'],
            'subscriber_id' => ['required', 'string', 'max:64'],
            'plan_type' => ['required', 'string', 'max:20'],
            'plan_name' => ['nullable', 'string', 'max:120'],
            'group_number' => ['nullable', 'string', 'max:64'],
            'relationship' => ['required', 'in:'.implode(',', array_keys(self::RELATIONSHIPS))],
            'start' => ['required', 'date'],
            'end' => ['nullable', 'date', 'after_or_equal:start'],
            'copay' => ['nullable', 'numeric', 'min:0', 'max:100000'],
            'copay_percent' => ['nullable', 'numeric', 'min:0', 'max:100'],
            'network' => ['nullable', 'string', 'max:80'],
        ]);
    }

    private function fill(array $c, array $data): array
    {
        $c['payor'] = [['reference' => 'Organization/'.$data['payor']]];
        $c['subscriberId'] = trim($data['subscriber_id']);
        if (($c['type']['coding'][0]['code'] ?? null) !== $data['plan_type']) {
            $display = self::PLAN_TYPES[$data['plan_type']] ?? $data['plan_type'];
            $c['type'] = ['coding' => [['system' => 'urn:payerdb:codes', 'code' => $data['plan_type'], 'display' => $display]], 'text' => $display];
        }
        $rel = $data['relationship'];
        $c['relationship'] = ['coding' => [['system' => 'http://terminology.hl7.org/CodeSystem/subscriber-relationship', 'code' => $rel, 'display' => self::RELATIONSHIPS[$rel]]], 'text' => self::RELATIONSHIPS[$rel]];
        if ($rel === 'self') {
            $c['subscriber'] = $c['beneficiary'];
        }
        $c['period'] = array_filter(['start' => $data['start'], 'end' => $data['end'] ?? null]);

        // plan / group class: edit the group class (or the first class), keep the others
        $classes = $c['class'] ?? [];
        $index = null;
        foreach ($classes as $i => $cl) {
            if (($cl['type']['coding'][0]['code'] ?? null) === 'group') {
                $index = $i;
                break;
            }
        }
        $index ??= $classes ? 0 : null;
        $value = trim((string) ($data['group_number'] ?? ''));
        $name = trim((string) ($data['plan_name'] ?? ''));
        if ($value !== '' || $name !== '') {
            $cl = $index !== null ? $classes[$index] : ['type' => ['coding' => [['system' => 'http://terminology.hl7.org/CodeSystem/coverage-class', 'code' => 'group']]]];
            $cl['value'] = $value !== '' ? $value : ($name !== '' ? $name : 'group');
            if ($name !== '') {
                $cl['name'] = $name;
            } else {
                unset($cl['name']);
            }
            if ($index !== null) {
                $classes[$index] = $cl;
            } else {
                $classes[] = $cl;
            }
        } elseif ($index !== null) {
            array_splice($classes, $index, 1);
        }
        if ($classes) {
            $c['class'] = array_values($classes);
        } else {
            unset($c['class']);
        }

        // fixed copay and copay percentage: replace the first of each, keep other costs (deductible, ...)
        $costs = [];
        $seen = [];
        foreach ($c['costToBeneficiary'] ?? [] as $cost) {
            [$kind] = self::costKind($cost);
            if (in_array($kind, ['copay', 'percent'], true) && ! isset($seen[$kind])) {
                $seen[$kind] = true;

                continue;
            }
            $costs[] = $cost;
        }
        if (isset($data['copay']) && $data['copay'] !== '') {
            $costs[] = ['type' => ['coding' => [['system' => self::COPAY_TYPE, 'code' => 'copay']]], 'valueMoney' => ['value' => round((float) $data['copay'], 2), 'currency' => 'USD']];
        }
        if (isset($data['copay_percent']) && $data['copay_percent'] !== '') {
            $costs[] = ['type' => ['coding' => [['system' => self::COPAY_TYPE, 'code' => 'copaypct']]],
                'valueQuantity' => ['value' => (float) $data['copay_percent'], 'unit' => '%', 'system' => 'http://unitsofmeasure.org', 'code' => '%']];
        }
        if ($costs) {
            $c['costToBeneficiary'] = $costs;
        } else {
            unset($c['costToBeneficiary']);
        }

        $network = trim((string) ($data['network'] ?? ''));
        if ($network !== '') {
            $c['network'] = $network;
        } else {
            unset($c['network']);
        }

        return $c;
    }

    /** ['copay', amount] for a fixed copay, ['percent', value] for a percentage, [null, null] otherwise. */
    private static function costKind(array $cost): array
    {
        $code = $cost['type']['coding'][0]['code'] ?? null;
        if (isset($cost['valueMoney']['value']) && ! in_array($code, ['deductible', 'maxoutofpocket'], true)) {
            return ['copay', $cost['valueMoney']['value']];
        }
        if (isset($cost['valueQuantity']['value'])) {
            return ['percent', $cost['valueQuantity']['value']];
        }

        return [null, null];
    }

    private static function groupClass(?array $c): ?array
    {
        foreach ($c['class'] ?? [] as $cl) {
            if (($cl['type']['coding'][0]['code'] ?? null) === 'group') {
                return $cl;
            }
        }

        return $c['class'][0] ?? null;
    }

    private function insurers(FhirClient $fhir): array
    {
        return app(RecordManager::class)->insurerChoices(
            FhirClient::resources($fhir->search('Organization', ['type' => 'ins', '_count' => 100, '_sort' => 'name']), 'Organization'));
    }
}
