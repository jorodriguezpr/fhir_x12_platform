<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Services\FhirClient;
use App\Services\FhirException;
use App\Services\RecordManager;
use App\Support\Fhir;
use App\Support\FhirForm;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\ValidationException;
use Illuminate\View\View;

/**
 * Providers (Practitioner) and organizations (insurers, facilities), and each insurer's provider network
 * (PractitionerRole / OrganizationAffiliation entries, see RecordManager).
 */
class DirectoryController extends Controller
{
    public const NPI = 'http://hl7.org/fhir/sid/us-npi';

    private const ORG_TYPE = 'http://terminology.hl7.org/CodeSystem/organization-type';

    public const ORG_TYPES = ['prov' => 'Healthcare provider (facility)', 'ins' => 'Insurance company', 'other' => 'Other'];

    public function __construct(private readonly RecordManager $records)
    {
    }

    public function providers(Request $request, FhirClient $fhir): View
    {
        $q = trim((string) $request->query('q', ''));
        $params = ['_count' => 100, '_sort' => 'family'];
        if ($q !== '') {
            if (preg_match('/^\d{10}$/', $q)) {
                $params['identifier'] = self::NPI.'|'.$q;
            } else {
                $params['name'] = $q;
            }
        }

        return view('directory.providers', [
            'practitioners' => FhirClient::resources($fhir->search('Practitioner', $params), 'Practitioner'),
            'q' => $q,
            'network' => $this->myNetwork(),
        ]);
    }

    public function organizations(Request $request, FhirClient $fhir): View
    {
        $q = trim((string) $request->query('q', ''));
        $type = $request->query('type');
        $params = ['_count' => 100, '_sort' => 'name'];
        if ($q !== '') {
            $params['name'] = $q;
        }
        if (in_array($type, ['ins', 'prov'], true)) {
            $params['type'] = $type;
        }

        return view('directory.organizations', [
            'organizations' => FhirClient::resources($fhir->search('Organization', $params), 'Organization'),
            'q' => $q,
            'type' => $type,
            'network' => $this->myNetwork(),
            'mine' => $this->records->insurerRef(),
        ]);
    }

    // ------------------------------------------------------------------ providers (Practitioner)

    public function provider(string $id, FhirClient $fhir): View
    {
        $practitioner = $fhir->read('Practitioner', $id);
        $role = RecordManager::NETWORK_SYSTEM.'|'.RecordManager::NETWORK_CODE;

        return view('directory.provider', [
            'practitioner' => $practitioner,
            'networks' => $this->entries($fhir, 'PractitionerRole', ['practitioner' => 'Practitioner/'.$id, 'role' => $role], 'organization'),
            'mine' => $this->records->insurerRef(),
            'manage' => $this->records->panel($practitioner),
        ]);
    }

    public function createProvider(): View
    {
        return view('directory.provider-form', ['practitioner' => null]);
    }

    public function storeProvider(Request $request, FhirClient $fhir): RedirectResponse
    {
        $practitioner = $this->fillProvider(['resourceType' => 'Practitioner', 'active' => true], $this->validatedProvider($request, $fhir, null));
        $created = $fhir->create($this->records->tagCreatedBy($practitioner));
        $note = '';
        if ($mine = $this->records->insurerRef()) {
            $this->records->addToNetwork($mine, 'Practitioner/'.$created['id']);
            $note = ' and added to your network';
        }

        return redirect()->route('directory.provider', $created['id'])->with('status', Fhir::name($created).' added'.$note.'.');
    }

    public function editProvider(string $id, FhirClient $fhir): View
    {
        return view('directory.provider-form', ['practitioner' => $this->changeable('Practitioner', $id, $fhir)]);
    }

    public function updateProvider(Request $request, string $id, FhirClient $fhir): RedirectResponse
    {
        $practitioner = $this->changeable('Practitioner', $id, $fhir);
        $practitioner = $this->fillProvider($practitioner, $this->validatedProvider($request, $fhir, $id));
        $fhir->update($practitioner);

        return redirect()->route('directory.provider', $id)->with('status', Fhir::name($practitioner).' saved.');
    }

    private function validatedProvider(Request $request, FhirClient $fhir, ?string $id): array
    {
        $data = $request->validate([
            'prefix' => ['nullable', 'string', 'max:20'],
            'given' => ['required', 'string', 'max:100'],
            'family' => ['required', 'string', 'max:100'],
            'npi' => ['nullable', 'digits:10'],
            'qualification' => ['nullable', 'string', 'max:60'],
        ] + FhirForm::contactRules());
        $this->checkNpiFree('Practitioner', $data['npi'] ?? null, $id, $fhir);

        return $data;
    }

    private function fillProvider(array $p, array $data): array
    {
        $p = FhirForm::withName($p, $data);
        $p = FhirForm::withIdentifier($p, self::NPI, $data['npi'] ?? null);
        $p = FhirForm::withTelecom($p, $data['phone'] ?? null, $data['email'] ?? null);
        $p = FhirForm::withAddress($p, $data);
        $qual = trim((string) ($data['qualification'] ?? ''));
        $current = isset($p['qualification'][0]) ? Fhir::code($p['qualification'][0]['code'] ?? null) : '';
        if ($qual === '') {
            if (isset($p['qualification'])) {
                array_shift($p['qualification']);
                if (! $p['qualification']) {
                    unset($p['qualification']);
                }
            }
        } elseif ($qual !== $current) {
            $p['qualification'][0] = ['code' => ['text' => $qual]];
        }

        return $p;
    }

    // ------------------------------------------------------------------ organizations

    public function organization(string $id, FhirClient $fhir): View
    {
        $org = $fhir->read('Organization', $id);
        $isInsurer = self::orgType($org) === 'ins';
        $role = RecordManager::NETWORK_SYSTEM.'|'.RecordManager::NETWORK_CODE;
        $ref = 'Organization/'.$id;
        $networks = $isInsurer
            // an insurer: the providers and facilities in its network
            ? array_merge(
                $this->entries($fhir, 'PractitionerRole', ['organization' => $ref, 'role' => $role], 'practitioner'),
                $this->entries($fhir, 'OrganizationAffiliation', ['primary-organization' => $ref, 'role' => $role], 'participatingOrganization'))
            // a facility: the insurers that have it in their network
            : $this->entries($fhir, 'OrganizationAffiliation', ['participating-organization' => $ref, 'role' => $role], 'organization');

        return view('directory.organization', [
            'organization' => $org,
            'isInsurer' => $isInsurer,
            'networks' => $networks,
            'mine' => $this->records->insurerRef(),
            'manage' => $this->records->panel($org),
        ]);
    }

    public function createOrganization(): View
    {
        return view('directory.organization-form', ['organization' => null, 'types' => $this->allowedOrgTypes()]);
    }

    public function storeOrganization(Request $request, FhirClient $fhir): RedirectResponse
    {
        $data = $this->validatedOrganization($request, $fhir, null);
        $org = $this->fillOrganization(['resourceType' => 'Organization', 'active' => true], $data);
        $created = $fhir->create($this->records->tagCreatedBy($org));
        $note = '';
        if ($data['type'] === 'prov' && ($mine = $this->records->insurerRef())) {
            $this->records->addToNetwork($mine, 'Organization/'.$created['id']);
            $note = ' and added to your network';
        }

        return redirect()->route('directory.organization', $created['id'])->with('status', Fhir::name($created).' added'.$note.'.');
    }

    public function editOrganization(string $id, FhirClient $fhir): View
    {
        $org = $this->changeable('Organization', $id, $fhir);
        $types = $this->allowedOrgTypes();
        $current = self::orgType($org);
        if ($current && ! isset($types[$current])) {
            $types = [$current => self::ORG_TYPES[$current] ?? $current] + $types; // keep its own type selectable
        }

        return view('directory.organization-form', ['organization' => $org, 'types' => $types]);
    }

    public function updateOrganization(Request $request, string $id, FhirClient $fhir): RedirectResponse
    {
        $org = $this->changeable('Organization', $id, $fhir);
        $org = $this->fillOrganization($org, $this->validatedOrganization($request, $fhir, $id, self::orgType($org)));
        $fhir->update($org);

        return redirect()->route('directory.organization', $id)->with('status', Fhir::name($org).' saved.');
    }

    public static function orgType(?array $org): ?string
    {
        foreach ($org['type'] ?? [] as $t) {
            foreach ($t['coding'] ?? [] as $c) {
                if (($c['system'] ?? null) === self::ORG_TYPE) {
                    return $c['code'] ?? null;
                }
            }
        }

        return $org['type'][0]['coding'][0]['code'] ?? null;
    }

    /** Insurance companies are added by administrators; insurer staff add facilities (and "other"). */
    private function allowedOrgTypes(): array
    {
        return PortalUser::fromSession()?->isAdmin() ? self::ORG_TYPES : array_diff_key(self::ORG_TYPES, ['ins' => true]);
    }

    private function validatedOrganization(Request $request, FhirClient $fhir, ?string $id, ?string $currentType = null): array
    {
        $types = array_keys($this->allowedOrgTypes());
        if ($currentType) {
            $types[] = $currentType;
        }
        $data = $request->validate([
            'name' => ['required', 'string', 'max:200'],
            'type' => ['required', 'in:'.implode(',', array_unique($types))],
            'npi' => ['nullable', 'digits:10'],
        ] + FhirForm::contactRules());
        $this->checkNpiFree('Organization', $data['npi'] ?? null, $id, $fhir);

        return $data;
    }

    private function fillOrganization(array $org, array $data): array
    {
        $org['name'] = trim($data['name']);
        if (self::orgType($org) !== $data['type']) {
            $org['type'] = [['coding' => [['system' => self::ORG_TYPE, 'code' => $data['type'], 'display' => self::ORG_TYPES[$data['type']] ?? $data['type']]]]];
        }
        $org = FhirForm::withIdentifier($org, self::NPI, $data['npi'] ?? null);
        $org = FhirForm::withTelecom($org, $data['phone'] ?? null, $data['email'] ?? null);

        return FhirForm::withAddress($org, $data);
    }

    // ------------------------------------------------------------------ helpers

    /** Reads a shared record the signed-in user may change, or stops with 403. */
    private function changeable(string $type, string $id, FhirClient $fhir): array
    {
        $resource = $fhir->read($type, $id);
        if (! $this->records->canChange($resource)) {
            abort(403, 'Only administrators, or the insurance company that added this record, may change it.');
        }

        return $resource;
    }

    private function checkNpiFree(string $type, ?string $npi, ?string $ownId, FhirClient $fhir): void
    {
        if (! $npi) {
            return;
        }
        foreach (FhirClient::resources($fhir->search($type, ['identifier' => self::NPI.'|'.$npi, '_elements' => 'id']), $type) as $r) {
            if ($r['id'] !== $ownId) {
                throw ValidationException::withMessages(['npi' => 'Another '.($type === 'Practitioner' ? 'provider' : 'organization').' already has this NPI.']);
            }
        }
    }

    /** The signed-in insurer's network entries by provider reference (empty when not an insurer). */
    private function myNetwork(): array
    {
        $mine = $this->records->insurerRef();

        return $mine ? $this->records->networkOf($mine) : [];
    }

    /**
     * Network entries found by a search, each with the record on the other side ($otherElement).
     *
     * @return list<array{entry: array, other: ?array}>
     */
    private function entries(FhirClient $fhir, string $type, array $params, string $otherElement): array
    {
        $out = [];
        $cache = [];
        foreach (FhirClient::resources($fhir->search($type, $params + ['_count' => 200]), $type) as $entry) {
            $otherRef = $entry[$otherElement]['reference'] ?? null;
            if ($otherRef && str_contains($otherRef, '/') && ! array_key_exists($otherRef, $cache)) {
                [$otherType, $otherId] = explode('/', $otherRef, 2);
                try {
                    $cache[$otherRef] = $fhir->read($otherType, $otherId);
                } catch (FhirException) {
                    $cache[$otherRef] = null;
                }
            }
            $out[] = ['entry' => $entry, 'other' => $otherRef ? ($cache[$otherRef] ?? null) : null];
        }

        return $out;
    }
}
