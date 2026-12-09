<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\FhirException;
use App\Services\RecordManager;
use App\Support\Fhir;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;

/** Enable / disable / delete any managed record, and network membership (insurer staff and administrators). */
class RecordController extends Controller
{
    public function __construct(private readonly RecordManager $records, private readonly FhirClient $fhir)
    {
    }

    public function status(Request $request, string $type, string $id): RedirectResponse
    {
        $resource = $this->load($type, $id);
        $enable = $request->boolean('enable');
        $this->records->setEnabled($type, $id, $enable);

        return back()->with('status', $this->label($resource).($enable ? ' enabled.' : ' disabled.'));
    }

    public function destroy(string $type, string $id): RedirectResponse
    {
        $resource = $this->load($type, $id);
        $plan = $this->records->deletePlan($resource);
        if ($plan['blockers']) {
            return back()->withErrors(['delete' => $this->label($resource).' cannot be deleted: it is used by '.RecordManager::describe($plan['blockers']).'. Disable it instead.']);
        }
        try {
            $this->records->delete($plan);
        } catch (FhirException $e) {
            if ($e->status === 409) {
                return back()->withErrors(['delete' => $this->label($resource).' cannot be deleted because other records use it. Disable it instead.']);
            }
            throw $e;
        }

        return redirect($this->afterDelete($resource))->with('status', $this->label($resource).' deleted.');
    }

    /** Adds a provider (Practitioner or Organization) to the signed-in insurer's network. */
    public function addToNetwork(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'type' => ['required', 'in:Practitioner,Organization'],
            'id' => ['required', 'string', 'regex:/^[A-Za-z0-9\-.]{1,64}$/'],
        ]);
        $mine = $this->records->insurerRef();
        if (! $mine) {
            abort(403, 'Your account is not linked to an insurance company.');
        }
        $providerRef = $data['type'].'/'.$data['id'];
        if ($providerRef === $mine) {
            return back()->withErrors(['network' => 'An insurance company cannot be in its own network.']);
        }
        $provider = $this->fhir->read($data['type'], $data['id']);
        if (! isset($this->records->networkOf($mine)[$providerRef])) {
            $this->records->addToNetwork($mine, $providerRef);
        }

        return back()->with('status', Fhir::name($provider).' added to your network.');
    }

    private function load(string $type, string $id): array
    {
        if (! in_array($type, RecordManager::TYPES, true)) {
            abort(404);
        }
        $resource = $this->fhir->read($type, $id);
        if (! $this->records->canChange($resource)) {
            abort(403, 'Only administrators, or the insurance company that added this record, may change it.');
        }

        return $resource;
    }

    private function label(array $r): string
    {
        return match ($r['resourceType']) {
            'Patient' => 'Patient '.Fhir::name($r),
            'Coverage' => 'Coverage '.($r['subscriberId'] ?? $r['id']),
            'Claim' => 'Claim '.(Fhir::identifier($r, 'urn:payerdb:claim') ?? $r['id']),
            'CoverageEligibilityResponse' => 'Eligibility check',
            'PaymentReconciliation' => 'Payment',
            'Practitioner', 'Organization' => Fhir::name($r),
            'PractitionerRole', 'OrganizationAffiliation' => 'Network entry',
            default => $r['resourceType'],
        };
    }

    private function afterDelete(array $r): string
    {
        return match ($r['resourceType']) {
            'Patient' => route('patients.index'),
            'Coverage' => route('patients.show', (string) Fhir::id($r['beneficiary']['reference'] ?? '')),
            'Claim' => route('claims.index'),
            'CoverageEligibilityResponse' => route('eligibility.index'),
            'PaymentReconciliation' => route('payments.index'),
            'Practitioner' => route('directory.providers'),
            'Organization' => route('directory.organizations'),
            default => url()->previous(),
        };
    }
}
