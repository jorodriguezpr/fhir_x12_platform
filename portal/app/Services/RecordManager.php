<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Services;

use App\Support\Fhir;
use App\Support\PortalUser;

/**
 * Enable / disable / delete for the records insurance company staff and administrators manage, and the
 * rules for who may change what.
 *
 * - "Disable" keeps the record and its history: active = false (Patient, Practitioner, Organization, network
 *   entries) or status = cancelled (Coverage, Claim, PaymentReconciliation, eligibility checks).
 * - "Delete" is offered only when nothing else uses the record. Records that belong to it are deleted with it
 *   in one transaction: a claim's adjudication (ClaimResponse), an eligibility answer's request, a provider's
 *   network entries. The FHIR server checks references too and refuses a delete that would break one.
 * - Providers and facilities are shared by every insurer: only administrators, or the insurer that added the
 *   record (meta.tag created-by), edit the shared record. Each insurer manages its own network.
 */
class RecordManager
{
    /** meta.tag system naming the insurer (Organization reference) that added a shared record. */
    public const CREATED_BY = 'urn:fhir-portal:created-by';

    /** PractitionerRole / OrganizationAffiliation code marking an insurer's network entry. */
    public const NETWORK_SYSTEM = 'urn:fhir-portal:role';

    public const NETWORK_CODE = 'network-provider';

    /** Stands for records the user may not see (another insurer's) in a delete plan's blockers. */
    public const OTHER_ORGANIZATION = 'Restricted/other-organization';

    /** Types managed through the generic enable/disable and delete actions. */
    public const TYPES = ['Patient', 'Coverage', 'Claim', 'CoverageEligibilityResponse', 'PaymentReconciliation',
        'Practitioner', 'Organization', 'PractitionerRole', 'OrganizationAffiliation'];

    /** Types whose enabled state is the boolean "active"; the others use status active / cancelled. */
    private const ACTIVE_FLAG = ['Patient', 'Practitioner', 'Organization', 'PractitionerRole', 'OrganizationAffiliation'];

    public function __construct(private readonly FhirClient $fhir)
    {
    }

    public static function enabled(array $resource): bool
    {
        if (in_array($resource['resourceType'] ?? '', self::ACTIVE_FLAG, true)) {
            return ($resource['active'] ?? true) !== false;
        }

        return ($resource['status'] ?? 'active') !== 'cancelled' && ($resource['status'] ?? 'active') !== 'entered-in-error';
    }

    /** "Organization/1109" for the signed-in insurer user, or null (not an insurer, or the link is not set). */
    public function insurerRef(?PortalUser $user = null): ?string
    {
        $user ??= PortalUser::fromSession();
        $claim = $user?->insurerClaim();
        if (! $claim) {
            return null;
        }
        if (preg_match('#^Organization/[A-Za-z0-9\-.]{1,64}$#', $claim)) {
            return $claim;
        }
        $key = 'insurer_ref.'.md5($claim);
        if (session()->has($key)) {
            return session($key);
        }
        $found = FhirClient::resources($this->fhir->search('Organization', ['identifier' => $claim, '_elements' => 'id']), 'Organization');
        $ref = count($found) === 1 ? 'Organization/'.$found[0]['id'] : null;
        session([$key => $ref]);

        return $ref;
    }

    /**
     * The insurance companies the signed-in user may pick: insurer staff only their own (the FHIR server refuses
     * the others anyway), everyone else all of them.
     */
    public function insurerChoices(array $organizations): array
    {
        $user = PortalUser::fromSession();
        if (! $user?->isInsurer() || $user->isAdmin()) {
            return $organizations;
        }
        $mine = $this->insurerRef($user);

        return array_values(array_filter($organizations, fn ($o) => 'Organization/'.($o['id'] ?? '') === $mine));
    }

    /** Whether the user may edit / disable / delete this particular record. */
    public function canChange(array $resource, ?PortalUser $user = null): bool
    {
        $user ??= PortalUser::fromSession();
        if (! $user?->canManage()) {
            return false;
        }
        if ($user->isAdmin()) {
            return true;
        }
        $type = $resource['resourceType'] ?? '';
        $mine = $this->insurerRef($user);
        if (in_array($type, ['Practitioner', 'Organization'], true)) {
            // shared directory records: the insurer that added it, or the insurer's own Organization
            return $mine !== null && ($type.'/'.($resource['id'] ?? '') === $mine || self::createdBy($resource) === $mine);
        }
        if (in_array($type, ['PractitionerRole', 'OrganizationAffiliation'], true)) {
            return $mine !== null && ($resource['organization']['reference'] ?? null) === $mine; // own network only
        }

        return true;
    }

    /**
     * What the "Manage" box on a detail page needs, or null when the user does not manage records.
     *
     * @return array{resource: array, can: bool, plan: ?array}|null
     */
    public function panel(array $resource): ?array
    {
        if (! PortalUser::fromSession()?->canManage()) {
            return null;
        }
        $can = $this->canChange($resource);

        return ['resource' => $resource, 'can' => $can, 'plan' => $can ? $this->deletePlan($resource) : null];
    }

    public static function createdBy(array $resource): ?string
    {
        foreach ($resource['meta']['tag'] ?? [] as $tag) {
            if (($tag['system'] ?? null) === self::CREATED_BY) {
                return $tag['code'] ?? null;
            }
        }

        return null;
    }

    /** Adds the created-by tag of the signed-in insurer to a new shared record. */
    public function tagCreatedBy(array $resource): array
    {
        $mine = $this->insurerRef();
        if ($mine) {
            $resource['meta']['tag'][] = ['system' => self::CREATED_BY, 'code' => $mine, 'display' => 'Added by this insurer'];
        }

        return $resource;
    }

    public function setEnabled(string $type, string $id, bool $enabled): array
    {
        $resource = $this->fhir->read($type, $id);
        $resource = $this->withEnabled($resource, $enabled);
        if ($type === 'CoverageEligibilityResponse' && ($ref = $resource['request']['reference'] ?? null)) {
            // the check is the request and its answer together
            $request = $this->fhir->read('CoverageEligibilityRequest', (string) Fhir::id($ref));
            $this->fhir->update($this->withEnabled($request, $enabled));
        }

        return $this->fhir->update($resource);
    }

    private function withEnabled(array $resource, bool $enabled): array
    {
        if (in_array($resource['resourceType'], self::ACTIVE_FLAG, true)) {
            $resource['active'] = $enabled;
        } else {
            $resource['status'] = $enabled ? 'active' : 'cancelled';
        }

        return $resource;
    }

    /**
     * What deleting this record means.
     *
     * @return array{delete: list<string>, blockers: list<string>, imported: bool}
     *               delete = "Type/id" of the record and the records that belong to it;
     *               blockers = records that use it (when not empty, it cannot be deleted)
     */
    public function deletePlan(array $resource): array
    {
        $target = $resource['resourceType'].'/'.$resource['id'];
        $delete = [$target];
        $blockers = [];
        if ($resource['resourceType'] === 'CoverageEligibilityResponse' && ($req = $resource['request']['reference'] ?? null)) {
            $delete[] = $req;
        }
        for ($i = 0; $i < count($delete); $i++) {
            [$type, $id] = explode('/', $delete[$i], 2);
            foreach ($this->referrers($type, $id) as $ref => $r) {
                if (in_array($ref, $delete, true) || in_array($ref, $blockers, true)) {
                    continue;
                }
                if (self::belongsTo($r, $delete[$i])) {
                    $delete[] = $ref;
                } else {
                    $blockers[] = $ref;
                }
            }
        }

        return ['delete' => $delete, 'blockers' => $blockers, 'imported' => Fhir::identifier($resource, 'urn:payerdb:') !== null];
    }

    /** Deletes the record and what belongs to it, in one transaction. */
    public function delete(array $plan): void
    {
        $this->fhir->transaction(array_map(fn ($ref) => ['request' => ['method' => 'DELETE', 'url' => $ref]], $plan['delete']));
    }

    /** Resources that reference Type/id, by "Type/id". */
    private function referrers(string $type, string $id): array
    {
        try {
            $bundle = $this->fhir->search($type, ['_id' => $id, '_revinclude' => '*', '_count' => 200]);
        } catch (FhirException $e) {
            if ($e->status !== 403) {
                throw $e;
            }
            // insurer staff: records of another insurer use it, so it is not theirs to delete
            return [self::OTHER_ORGANIZATION => []];
        }
        $out = [];
        foreach ($bundle['entry'] ?? [] as $e) {
            $r = $e['resource'] ?? null;
            if ($r && ($e['search']['mode'] ?? null) === 'include') {
                $out[$r['resourceType'].'/'.$r['id']] = $r;
            }
        }

        return $out;
    }

    /** Whether $r is part of $parent (deleted together with it) rather than a separate record using it. */
    private static function belongsTo(array $r, string $parent): bool
    {
        $type = $r['resourceType'] ?? '';
        if ($type === 'ClaimResponse' && str_starts_with($parent, 'Claim/')) {
            return ($r['request']['reference'] ?? null) === $parent;
        }
        if (in_array($type, ['PractitionerRole', 'OrganizationAffiliation'], true)) {
            return self::isNetworkEntry($r);
        }

        return false;
    }

    public static function isNetworkEntry(array $r): bool
    {
        foreach ($r['code'] ?? [] as $concept) {
            foreach ($concept['coding'] ?? [] as $c) {
                if (($c['system'] ?? null) === self::NETWORK_SYSTEM && ($c['code'] ?? null) === self::NETWORK_CODE) {
                    return true;
                }
            }
        }

        return false;
    }

    /** The insurer's network entries, by the provider they are for ("Practitioner/1" / "Organization/2"). */
    public function networkOf(string $insurerRef): array
    {
        $out = [];
        $role = self::NETWORK_SYSTEM.'|'.self::NETWORK_CODE;
        foreach (FhirClient::resources($this->fhir->search('PractitionerRole', ['organization' => $insurerRef, 'role' => $role, '_count' => 500])) as $r) {
            $out[$r['practitioner']['reference'] ?? ''] = $r;
        }
        foreach (FhirClient::resources($this->fhir->search('OrganizationAffiliation', ['primary-organization' => $insurerRef, 'role' => $role, '_count' => 500])) as $r) {
            $out[$r['participatingOrganization']['reference'] ?? ''] = $r;
        }

        return $out;
    }

    /** Adds a provider (Practitioner or Organization) to the insurer's network. */
    public function addToNetwork(string $insurerRef, string $providerRef): array
    {
        $code = [['coding' => [['system' => self::NETWORK_SYSTEM, 'code' => self::NETWORK_CODE, 'display' => 'In-network provider']], 'text' => 'In-network provider']];
        $period = ['start' => now()->toDateString()];
        $resource = str_starts_with($providerRef, 'Practitioner/')
            ? ['resourceType' => 'PractitionerRole', 'active' => true, 'period' => $period, 'practitioner' => ['reference' => $providerRef],
                'organization' => ['reference' => $insurerRef], 'code' => $code]
            : ['resourceType' => 'OrganizationAffiliation', 'active' => true, 'period' => $period, 'organization' => ['reference' => $insurerRef],
                'participatingOrganization' => ['reference' => $providerRef], 'network' => [['reference' => $insurerRef]], 'code' => $code];

        return $this->fhir->create($resource);
    }

    /** "3 claims, 1 coverage" for a list of blocking references. */
    public static function describe(array $refs): string
    {
        $labels = ['Claim' => 'claim', 'ClaimResponse' => 'claim adjudication', 'Coverage' => 'coverage', 'PaymentReconciliation' => 'payment',
            'CoverageEligibilityRequest' => 'eligibility request', 'CoverageEligibilityResponse' => 'eligibility answer', 'Observation' => 'observation',
            'PractitionerRole' => 'provider role', 'OrganizationAffiliation' => 'organization link', 'Patient' => 'patient', 'Organization' => 'organization',
            'Practitioner' => 'provider', 'Restricted' => 'record of another organization'];
        $counts = [];
        foreach ($refs as $ref) {
            $type = explode('/', $ref)[0];
            $counts[$type] = ($counts[$type] ?? 0) + 1;
        }
        $parts = [];
        foreach ($counts as $type => $n) {
            $label = $labels[$type] ?? $type;
            $parts[] = $n.' '.($n === 1 ? $label : $label.'s');
        }

        return implode(', ', $parts);
    }
}
