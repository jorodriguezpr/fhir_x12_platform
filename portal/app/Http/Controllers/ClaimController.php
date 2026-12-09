<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\RecordManager;
use App\Support\Fhir;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;

/** Claims and pre-authorizations: Claim/$submit, adjudicated into a ClaimResponse. */
class ClaimController extends Controller
{
    public function index(Request $request, FhirClient $fhir): View
    {
        $params = ['_sort' => '-created', '_count' => 50, '_include' => ['Claim:patient', 'Claim:insurer']];
        foreach (['status', 'use'] as $f) {
            if ($request->filled($f)) {
                $params[$f] = $request->query($f);
            }
        }
        $claims = $fhir->search('Claim', $params);
        $responses = $fhir->search('ClaimResponse', ['_count' => 200]);
        $byClaim = [];
        foreach (FhirClient::resources($responses) as $r) {
            $byClaim[$r['request']['reference'] ?? ''] ??= $r;
        }

        return view('claims.index', [
            'claims' => FhirClient::resources($claims, 'Claim'),
            'included' => FhirClient::included($claims),
            'responsesByClaim' => $byClaim,
            'filters' => $request->only(['status', 'use']),
        ]);
    }

    public function show(string $id, FhirClient $fhir, RecordManager $records): View
    {
        $claim = $fhir->read('Claim', $id);
        $user = PortalUser::fromSession();
        if ($user->isPatient() && Fhir::id($claim['patient']['reference'] ?? null) !== $user->patientId()) {
            abort(403, 'You can only see your own claims.');
        }
        $responses = FhirClient::resources($fhir->search('ClaimResponse', ['request' => 'Claim/'.$id, '_sort' => '-created']), 'ClaimResponse');
        $refs = array_filter([
            $claim['patient']['reference'] ?? null,
            $claim['insurer']['reference'] ?? null,
            $claim['provider']['reference'] ?? null,
            $claim['insurance'][0]['coverage']['reference'] ?? null,
        ], fn ($r) => $r && str_contains($r, '/') && ! str_contains($r, '?'));
        $linked = [];
        foreach ($refs as $ref) {
            [$type, $rid] = explode('/', $ref, 2);
            $linked[$ref] = $fhir->read($type, $rid);
        }

        $manage = $records->panel($claim);

        return view('claims.show', compact('claim', 'responses', 'linked', 'manage'));
    }

    public function create(Request $request, FhirClient $fhir): View
    {
        $patientId = $request->query('patient');
        $correcting = null;
        if ($request->filled('correct')) {
            // "Correct claim": a new claim prefilled from the original, which is cancelled when the new one is submitted
            if (! PortalUser::fromSession()?->canManage()) {
                abort(403, 'Only insurance company staff and administrators can correct claims.');
            }
            $correcting = $fhir->read('Claim', (string) $request->query('correct'));
            $patientId = Fhir::id($correcting['patient']['reference'] ?? null);
            if (! session()->hasOldInput()) {
                session()->flashInput(self::prefill($correcting));
            }
        }
        $patient = $patientId ? $fhir->read('Patient', $patientId) : null;
        $coverages = $patient
            ? FhirClient::resources($fhir->search('Coverage', ['beneficiary' => 'Patient/'.$patientId, 'status' => 'active', '_include' => 'Coverage:payor']), 'Coverage')
            : [];
        $practitioners = array_values(array_filter(
            FhirClient::resources($fhir->search('Practitioner', ['_count' => 100, '_sort' => 'family']), 'Practitioner'),
            fn ($p) => ($p['active'] ?? true) !== false, // disabled providers cannot bill
        ));

        return view('claims.create', compact('patient', 'coverages', 'practitioners', 'correcting'));
    }

    /** Form values (as old input) from an existing claim. */
    private static function prefill(array $claim): array
    {
        $items = [];
        foreach ($claim['item'] ?? [] as $item) {
            $items[] = [
                'code' => $item['productOrService']['coding'][0]['code'] ?? '',
                'description' => $item['productOrService']['text'] ?? ($item['productOrService']['coding'][0]['display'] ?? ''),
                'quantity' => $item['quantity']['value'] ?? 1,
                'unit_price' => $item['unitPrice']['value'] ?? '',
            ];
        }
        $provider = $claim['provider']['reference'] ?? '';

        return [
            'coverage' => Fhir::id($claim['insurance'][0]['coverage']['reference'] ?? null),
            'provider' => str_starts_with($provider, 'Practitioner/') ? Fhir::id($provider) : null,
            'use' => $claim['use'] ?? 'claim',
            'type' => $claim['type']['coding'][0]['code'] ?? 'professional',
            'priority' => $claim['priority']['coding'][0]['code'] ?? 'normal',
            'service_date' => $claim['billablePeriod']['start'] ?? ($claim['item'][0]['servicedDate'] ?? now()->toDateString()),
            'diagnosis' => $claim['diagnosis'][0]['diagnosisCodeableConcept']['coding'][0]['code'] ?? '',
            'items' => array_slice($items, 0, 5),
        ];
    }

    public function store(Request $request, FhirClient $fhir, RecordManager $records): RedirectResponse
    {
        $data = $request->validate([
            'patient' => ['required', 'string', 'max:64'],
            'coverage' => ['required', 'string', 'max:64'],
            'provider' => ['required', 'string', 'max:64'],
            'use' => ['required', 'in:claim,preauthorization,predetermination'],
            'type' => ['required', 'in:professional,institutional,oral,pharmacy,vision'],
            'priority' => ['required', 'in:stat,normal,deferred'],
            'service_date' => ['required', 'date'],
            'diagnosis' => ['nullable', 'string', 'max:20'],
            'items' => ['required', 'array', 'min:1'],
            'items.*.code' => ['nullable', 'string', 'max:20'],
            'items.*.description' => ['nullable', 'string', 'max:200'],
            'items.*.quantity' => ['nullable', 'numeric', 'min:1'],
            'items.*.unit_price' => ['nullable', 'numeric', 'min:0'],
            'correct' => ['nullable', 'string', 'regex:/^[A-Za-z0-9\-.]{1,64}$/'],
        ]);
        if (! empty($data['correct']) && ! PortalUser::fromSession()?->canManage()) {
            abort(403, 'Only insurance company staff and administrators can correct claims.');
        }

        $coverage = $fhir->read('Coverage', $data['coverage']);
        $insurer = $coverage['payor'][0]['reference'] ?? null;

        $items = [];
        $total = 0.0;
        foreach ($data['items'] as $row) {
            if (empty($row['code']) && empty($row['description'])) {
                continue;
            }
            $qty = (float) ($row['quantity'] ?? 1);
            $price = (float) ($row['unit_price'] ?? 0);
            $net = round($qty * $price, 2);
            $total += $net;
            $code = trim((string) ($row['code'] ?? ''));
            $items[] = [
                'sequence' => count($items) + 1,
                'productOrService' => array_filter([
                    'coding' => $code !== '' ? [array_filter([
                        'system' => preg_match('/^\d{4}[0-9FTU]$/', $code) ? 'http://www.ama-assn.org/go/cpt' : null,
                        'code' => $code,
                        'display' => $row['description'] ?? null,
                    ])] : null,
                    'text' => $row['description'] ?? null,
                ]),
                'servicedDate' => $data['service_date'],
                'quantity' => ['value' => $qty],
                'unitPrice' => ['value' => $price, 'currency' => 'USD'],
                'net' => ['value' => $net, 'currency' => 'USD'],
            ];
        }
        if (! $items) {
            return back()->withInput()->withErrors(['items' => 'Add at least one service line.']);
        }

        $claim = [
            'resourceType' => 'Claim',
            'status' => 'active',
            'type' => ['coding' => [['system' => 'http://terminology.hl7.org/CodeSystem/claim-type', 'code' => $data['type']]]],
            'use' => $data['use'],
            'patient' => ['reference' => 'Patient/'.$data['patient']],
            'billablePeriod' => ['start' => $data['service_date'], 'end' => $data['service_date']],
            'created' => now()->toIso8601String(),
            'insurer' => ['reference' => $insurer],
            'provider' => ['reference' => 'Practitioner/'.$data['provider']],
            'priority' => ['coding' => [['system' => 'http://terminology.hl7.org/CodeSystem/processpriority', 'code' => $data['priority']]]],
            'insurance' => [['sequence' => 1, 'focal' => true, 'coverage' => ['reference' => 'Coverage/'.$data['coverage']]]],
            'item' => $items,
            'total' => ['value' => round($total, 2), 'currency' => 'USD'],
        ];
        if (! empty($data['diagnosis'])) {
            $claim['diagnosis'] = [['sequence' => 1, 'diagnosisCodeableConcept' => ['coding' => [[
                'system' => 'http://hl7.org/fhir/sid/icd-10-cm', 'code' => strtoupper($data['diagnosis']),
            ]]]]];
            foreach ($claim['item'] as &$item) {
                $item['diagnosisSequence'] = [1];
            }
            unset($item);
        }

        if (! empty($data['correct'])) {
            // FHIR's way to say "this claim replaces that one"; the original is then cancelled
            $claim['related'] = [['claim' => ['reference' => 'Claim/'.$data['correct']], 'relationship' => ['coding' => [[
                'system' => 'http://terminology.hl7.org/CodeSystem/ex-relatedclaimrelationship', 'code' => 'prior', 'display' => 'Prior Claim',
            ]]]]];
        }

        $response = $fhir->submit('Claim', $claim);
        $note = '';
        if (! empty($data['correct'])) {
            $records->setEnabled('Claim', $data['correct'], false);
            $note = ' The original claim was cancelled.';
        }

        return redirect()->route('claims.show', Fhir::id($response['request']['reference']))
            ->with('status', 'Claim submitted: '.($response['disposition'] ?? $response['outcome']).$note);
    }
}
