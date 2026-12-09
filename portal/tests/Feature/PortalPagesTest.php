<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class PortalPagesTest extends TestCase
{
    private array $patient = ['resourceType' => 'Patient', 'id' => '1052', 'name' => [['family' => 'Smith', 'given' => ['John']]], 'birthDate' => '1980-03-20', 'gender' => 'male'];

    private array $coverage = ['resourceType' => 'Coverage', 'id' => '1133', 'status' => 'active', 'subscriberId' => 'BCX111',
        'beneficiary' => ['reference' => 'Patient/1052'], 'payor' => [['reference' => 'Organization/1101']],
        'period' => ['start' => '2025-01-01', 'end' => '2099-12-31']];

    private function fakeFhir(): void
    {
        Http::fake(function ($request) {
            $path = parse_url($request->url(), PHP_URL_PATH);
            parse_str((string) parse_url($request->url(), PHP_URL_QUERY), $q);

            return match (true) {
                str_ends_with($path, '/Patient/1052') => Http::response($this->patient),
                str_ends_with($path, '/Coverage/1133') => Http::response($this->coverage),
                str_ends_with($path, '/Claim/$submit') => Http::response(['resourceType' => 'ClaimResponse', 'id' => '9', 'outcome' => 'complete',
                    'request' => ['reference' => 'Claim/8'], 'disposition' => 'Claim settled']),
                str_ends_with($path, '/Coverage') => Http::response(self::bundle([$this->coverage])),
                isset($q['_summary']) => Http::response(['resourceType' => 'Bundle', 'total' => 3]),
                default => Http::response(self::bundle([])),
            };
        });
    }

    public function test_staff_dashboard(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/')->assertOk()->assertSee('Latest claims')->assertSee('Patients');
        Http::assertSent(fn ($r) => $r->hasHeader('Authorization') && str_starts_with($r->header('Authorization')[0], 'Bearer '));
    }

    public function test_patient_sees_only_own_records(): void
    {
        $this->fakeFhir();
        $this->signIn([], '1052')->get('/')->assertRedirect(route('patients.show', '1052'));
        $this->signIn([], '1052')->get('/patients/1052')->assertOk()->assertSee('John Smith')->assertSee('In force');
        $this->signIn([], '1052')->get('/patients/1051')->assertForbidden();
        $this->signIn([], '1052')->get('/claims')->assertForbidden();
        $this->signIn([], '1052')->get('/admin')->assertForbidden();
    }

    public function test_admin_page_needs_admin_role(): void
    {
        $this->signIn(['fhir-user'])->get('/admin')->assertForbidden();
    }

    public function test_submitting_a_claim_sends_a_standard_fhir_claim(): void
    {
        $this->fakeFhir();
        $this->signIn()->post('/claims', [
            'patient' => '1052', 'coverage' => '1133', 'provider' => '1116', 'use' => 'claim', 'type' => 'professional',
            'priority' => 'normal', 'service_date' => '2026-12-01', 'diagnosis' => 'j06.9',
            'items' => [['code' => '99213', 'description' => 'Office visit', 'quantity' => 1, 'unit_price' => 150],
                ['code' => '', 'description' => '', 'quantity' => 1, 'unit_price' => '']],
        ])->assertRedirect(route('claims.show', '8'));

        Http::assertSent(function ($r) {
            if (! str_ends_with(parse_url($r->url(), PHP_URL_PATH), '/Claim/$submit')) {
                return false;
            }
            $claim = $r->data()['parameter'][0]['resource'];

            return $r->data()['resourceType'] === 'Parameters'
                && $claim['resourceType'] === 'Claim'
                && $claim['insurer']['reference'] === 'Organization/1101'      // taken from the coverage's payor
                && $claim['insurance'][0]['coverage']['reference'] === 'Coverage/1133'
                && count($claim['item']) === 1                                   // the empty line is dropped
                && $claim['item'][0]['net']['value'] == 150
                && $claim['item'][0]['productOrService']['coding'][0]['system'] === 'http://www.ama-assn.org/go/cpt'
                && $claim['diagnosis'][0]['diagnosisCodeableConcept']['coding'][0]['code'] === 'J06.9';
        });
    }

    public function test_fhir_errors_are_shown_not_thrown(): void
    {
        Http::fake(['*' => Http::response(['resourceType' => 'OperationOutcome', 'issue' => [['diagnostics' => 'Referenced resource Patient/9 does not exist']]], 400)]);
        $this->signIn()->get('/patients/9')->assertStatus(502)->assertSee('Referenced resource Patient/9 does not exist');
    }
}
