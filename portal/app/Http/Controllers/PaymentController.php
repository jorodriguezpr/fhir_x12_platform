<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\RecordManager;
use App\Support\Fhir;
use App\Support\PaymentValidator;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;

/** Payments from medical plans: PaymentReconciliation resources, checked against the ClaimResponses they pay. */
class PaymentController extends Controller
{
    public function index(FhirClient $fhir): View
    {
        $responses = $this->claimResponses($fhir);
        $recBundle = $fhir->search('PaymentReconciliation', ['_sort' => '-created', '_count' => 50, '_include' => 'PaymentReconciliation:payment-issuer']);
        $reconciliations = [];
        $paidResponses = [];
        foreach (FhirClient::resources($recBundle, 'PaymentReconciliation') as $rec) {
            $reconciliations[] = ['resource' => $rec, 'check' => PaymentValidator::validate($rec, $responses)];
            if (! RecordManager::enabled($rec)) {
                continue; // a cancelled payment pays nothing
            }
            foreach ($rec['detail'] ?? [] as $d) {
                if (isset($d['response']['reference'])) {
                    $paidResponses[$d['response']['reference']] = true;
                }
            }
        }
        // Claims the plans said they would pay, with no payment recorded yet
        $outstanding = [];
        $cancelled = $this->cancelledClaims($fhir);
        foreach ($responses as $ref => $r) {
            if (isset($cancelled[$r['request']['reference'] ?? ''])) {
                continue;
            }
            $expected = PaymentValidator::expected($r);
            if ($expected !== null && $expected > 0 && ! isset($paidResponses[$ref])) {
                $outstanding[$ref] = ['response' => $r, 'expected' => $expected];
            }
        }

        return view('payments.index', [
            'reconciliations' => $reconciliations,
            'outstanding' => $outstanding,
            'included' => FhirClient::included($recBundle),
        ]);
    }

    public function create(Request $request, FhirClient $fhir): View
    {
        $insurers = app(RecordManager::class)->insurerChoices(
            FhirClient::resources($fhir->search('Organization', ['type' => 'ins', '_count' => 100, '_sort' => 'name']), 'Organization'));
        $issuer = $request->query('insurer') ?? (count($insurers) === 1 && PortalUser::fromSession()?->isInsurer() ? $insurers[0]['id'] : null);
        $responses = [];
        if ($issuer) {
            $cancelled = $this->cancelledClaims($fhir);
            foreach ($this->claimResponses($fhir, ['insurer' => 'Organization/'.$issuer]) as $ref => $r) {
                if (PaymentValidator::expected($r) !== null && ! isset($cancelled[$r['request']['reference'] ?? ''])) {
                    $responses[$ref] = $r;
                }
            }
        }

        return view('payments.create', compact('insurers', 'issuer', 'responses'));
    }

    public function store(Request $request, FhirClient $fhir): RedirectResponse
    {
        $data = $request->validate([
            'insurer' => ['required', 'string', 'max:64'],
            'payment_date' => ['required', 'date'],
            'payment_identifier' => ['nullable', 'string', 'max:100'],
            'lines' => ['required', 'array'],
            'lines.*.response' => ['required', 'string', 'max:64'],
            'lines.*.amount' => ['nullable', 'numeric', 'min:0'],
        ]);

        $details = [];
        $total = 0.0;
        foreach ($data['lines'] as $line) {
            if (! isset($line['amount']) || $line['amount'] === '' || $line['amount'] === null) {
                continue;
            }
            $amount = round((float) $line['amount'], 2);
            $response = $fhir->read('ClaimResponse', $line['response']);
            $total += $amount;
            $details[] = [
                'type' => ['coding' => [['system' => 'http://terminology.hl7.org/CodeSystem/payment-type', 'code' => 'payment']]],
                'request' => ['reference' => $response['request']['reference']],
                'response' => ['reference' => 'ClaimResponse/'.$response['id']],
                'date' => $data['payment_date'],
                'amount' => ['value' => $amount, 'currency' => 'USD'],
            ];
        }
        if (! $details) {
            return back()->withInput()->withErrors(['lines' => 'Enter the amount paid for at least one claim.']);
        }

        $reconciliation = [
            'resourceType' => 'PaymentReconciliation',
            'status' => 'active',
            'created' => now()->toIso8601String(),
            'paymentIssuer' => ['reference' => 'Organization/'.$data['insurer']],
            'outcome' => 'complete',
            'disposition' => 'Payment recorded in the portal',
            'paymentDate' => $data['payment_date'],
            'paymentAmount' => ['value' => round($total, 2), 'currency' => 'USD'],
            'detail' => $details,
        ];
        if (! empty($data['payment_identifier'])) {
            $reconciliation['paymentIdentifier'] = ['system' => 'urn:payment:reference', 'value' => $data['payment_identifier']];
        }

        $created = $fhir->create($reconciliation);

        return redirect()->route('payments.show', $created['id'])->with('status', 'Payment recorded.');
    }

    public function show(string $id, FhirClient $fhir, RecordManager $records): View
    {
        $rec = $fhir->read('PaymentReconciliation', $id);
        $responses = [];
        foreach ($rec['detail'] ?? [] as $d) {
            $ref = $d['response']['reference'] ?? null;
            if ($ref && ! isset($responses[$ref])) {
                $responses[$ref] = $fhir->read('ClaimResponse', Fhir::id($ref));
            }
        }
        $issuerRef = $rec['paymentIssuer']['reference'] ?? null;
        $issuer = $issuerRef ? $fhir->read('Organization', Fhir::id($issuerRef)) : null;

        return view('payments.show', ['rec' => $rec, 'issuer' => $issuer, 'check' => PaymentValidator::validate($rec, $responses), 'manage' => $records->panel($rec)]);
    }

    /** "Claim/{id}" => true for every cancelled claim (they are no longer paid). */
    private function cancelledClaims(FhirClient $fhir): array
    {
        $out = [];
        foreach (FhirClient::resources($fhir->search('Claim', ['status' => 'cancelled', '_elements' => 'id', '_count' => 1000]), 'Claim') as $c) {
            $out['Claim/'.$c['id']] = true;
        }

        return $out;
    }

    /** @return array<string, array> ClaimResponses by "ClaimResponse/{id}" */
    private function claimResponses(FhirClient $fhir, array $params = []): array
    {
        $out = [];
        foreach (FhirClient::resources($fhir->search('ClaimResponse', $params + ['_count' => 500]), 'ClaimResponse') as $r) {
            $out['ClaimResponse/'.$r['id']] = $r;
        }

        return $out;
    }
}
