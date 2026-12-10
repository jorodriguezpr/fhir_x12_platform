<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use Illuminate\Http\Client\Request;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

/** Insurance company staff and administrators: add / edit / enable-disable / delete, provider networks. */
class RecordManagementTest extends TestCase
{
    private const INSURER = 'Organization/1109';

    private array $patient = ['resourceType' => 'Patient', 'id' => '1052', 'active' => true,
        'identifier' => [['system' => 'urn:payerdb:patient', 'value' => '1052']],
        'name' => [['family' => 'Smith', 'given' => ['John']]], 'birthDate' => '1980-03-20', 'gender' => 'male',
        'telecom' => [['system' => 'phone', 'value' => '555-0100'], ['system' => 'fax', 'value' => '555-0199']]];

    /** Requests the portal sent to the FHIR server, in order. */
    private array $sent = [];

    private function signInInsurer(): static
    {
        return $this->signIn(['fhir-insurer', 'fhir-user'], null, ['insurer' => self::INSURER]);
    }

    /** @param array<string, mixed> $routes "METHOD path-suffix" (or "METHOD path?query-part") => response body */
    private function fakeFhir(array $routes = []): void
    {
        Http::fake(function (Request $request) use ($routes) {
            $path = parse_url($request->url(), PHP_URL_PATH);
            $query = (string) parse_url($request->url(), PHP_URL_QUERY);
            $this->sent[] = [$request->method(), $path, $query, $request->data()];
            foreach ($routes as $key => $body) {
                [$method, $match] = explode(' ', $key, 2);
                [$suffix, $q] = array_pad(explode('?', $match, 2), 2, null);
                if ($request->method() === $method && str_ends_with($path, $suffix) && ($q === null || str_contains(urldecode($query), $q))) {
                    return Http::response($body);
                }
            }
            if ($request->method() === 'GET') {
                return Http::response(self::bundle([]));
            }

            return Http::response($request->data() + ['id' => 'new1']);
        });
    }

    private function sentWith(string $method, string $suffix): array
    {
        return array_values(array_filter($this->sent, fn ($s) => $s[0] === $method && str_ends_with($s[1], $suffix)));
    }

    public function test_staff_without_insurer_role_cannot_manage(): void
    {
        $this->fakeFhir();
        $this->signIn(['fhir-user'])->get('/patients-new')->assertForbidden();
        $this->signIn(['fhir-user'])->post('/records/Patient/1052/status', ['enable' => 0])->assertForbidden();
        $this->signIn(['fhir-user'])->delete('/records/Patient/1052')->assertForbidden();
        $this->signIn([], '1052')->get('/providers-new')->assertForbidden();
    }

    public function test_insurer_adds_a_patient(): void
    {
        $this->fakeFhir();
        $this->signInInsurer()->get('/patients-new')->assertOk()->assertSee('Add patient');
        $this->signInInsurer()->post('/patients', [
            'given' => 'Ana María', 'family' => 'Rivera', 'birth_date' => '1990-05-01', 'gender' => 'female',
            'phone' => '787-555-0101', 'email' => 'ana@example.org', 'city' => 'San Juan', 'record_number' => 'MRN-77',
        ])->assertRedirect(route('patients.show', 'new1'));

        $created = $this->sentWith('POST', '/Patient')[0][3];
        $this->assertSame('Patient', $created['resourceType']);
        $this->assertTrue($created['active']);
        $this->assertSame(['Ana', 'María'], $created['name'][0]['given']);
        $this->assertSame('Rivera', $created['name'][0]['family']);
        $this->assertSame('San Juan', $created['address'][0]['city']);
        $this->assertSame(['system' => 'urn:fhir-portal:patient', 'value' => 'MRN-77'], $created['identifier'][0]);
        $this->assertSame(['urn:fhir-portal:created-by', self::INSURER], [$created['meta']['tag'][0]['system'], $created['meta']['tag'][0]['code']],
            'the tag makes the new patient one of the insurer\'s members on the FHIR server');
    }

    public function test_insurer_staff_only_pick_their_own_insurer(): void
    {
        $orgs = self::bundle([
            ['resourceType' => 'Organization', 'id' => '1109', 'name' => 'Bayshore Health Plan'],
            ['resourceType' => 'Organization', 'id' => '2025', 'name' => 'Sample Payer'],
        ]);
        $this->fakeFhir(['GET /Organization?type=ins' => $orgs, 'GET /Patient/1052' => $this->patient]);
        $this->signInInsurer()->get('/eligibility/new?patient=1052')->assertOk()->assertSee('Bayshore Health Plan')->assertDontSee('Sample Payer');
        $this->signInInsurer()->get('/payments/new')->assertOk()->assertSee('Bayshore Health Plan')->assertDontSee('Sample Payer');
        $this->signIn(['fhir-user'])->get('/eligibility/new?patient=1052')->assertOk()->assertSee('Bayshore Health Plan')->assertSee('Sample Payer');
    }

    public function test_records_of_another_insurer_block_a_delete(): void
    {
        Http::fake(function (Request $request) {
            if (str_contains(urldecode((string) parse_url($request->url(), PHP_URL_QUERY)), '_revinclude=*')) {
                return Http::response(['resourceType' => 'OperationOutcome', 'issue' => [['severity' => 'error', 'code' => 'forbidden']]], 403);
            }
            if (str_ends_with(parse_url($request->url(), PHP_URL_PATH), '/Patient/1052')) {
                return Http::response($this->patient);
            }

            return Http::response(self::bundle([]));
        });
        $this->signInInsurer()->delete('/records/Patient/1052')->assertSessionHasErrors('delete');
        $this->assertStringContainsString('1 record of another organization', session('errors')->first('delete'));
    }

    public function test_editing_a_patient_keeps_what_the_form_does_not_show(): void
    {
        $this->fakeFhir(['GET /Patient/1052' => $this->patient]);
        $this->signInInsurer()->put('/patients/1052', [
            'given' => 'John', 'family' => 'Smithers', 'birth_date' => '1980-03-20', 'gender' => 'male', 'phone' => '555-0200',
        ])->assertRedirect(route('patients.show', '1052'));

        $saved = $this->sentWith('PUT', '/Patient/1052')[0][3];
        $this->assertSame('Smithers', $saved['name'][0]['family']);
        $this->assertSame('urn:payerdb:patient', $saved['identifier'][0]['system']);          // kept
        $this->assertContains(['system' => 'fax', 'value' => '555-0199'], $saved['telecom']);  // kept
        $this->assertContains(['system' => 'phone', 'value' => '555-0200'], $saved['telecom']); // replaced
        $this->assertCount(2, $saved['telecom']);
    }

    public function test_disabling_sets_active_false_or_status_cancelled(): void
    {
        $this->fakeFhir([
            'GET /Patient/1052' => $this->patient,
            'GET /Claim/8' => ['resourceType' => 'Claim', 'id' => '8', 'status' => 'active'],
        ]);
        $this->signInInsurer()->from('/patients/1052')->post('/records/Patient/1052/status', ['enable' => '0'])->assertRedirect('/patients/1052');
        $this->assertFalse($this->sentWith('PUT', '/Patient/1052')[0][3]['active']);

        $this->signInInsurer()->from('/claims/8')->post('/records/Claim/8/status', ['enable' => '0']);
        $this->assertSame('cancelled', $this->sentWith('PUT', '/Claim/8')[0][3]['status']);
    }

    public function test_a_record_in_use_is_not_deleted(): void
    {
        $this->fakeFhir([
            'GET /Patient/1052' => $this->patient,
            'GET /Patient?_revinclude' => ['resourceType' => 'Bundle', 'entry' => [
                ['resource' => $this->patient, 'search' => ['mode' => 'match']],
                ['resource' => ['resourceType' => 'Coverage', 'id' => '1133'], 'search' => ['mode' => 'include']],
                ['resource' => ['resourceType' => 'Claim', 'id' => '8'], 'search' => ['mode' => 'include']],
            ]],
        ]);
        $this->signInInsurer()->from('/patients/1052')->delete('/records/Patient/1052')
            ->assertRedirect('/patients/1052')->assertSessionHasErrors('delete');
        $this->assertSame([], $this->sentWith('POST', '/fhir'));   // no transaction
        $this->assertSame([], $this->sentWith('DELETE', '/Patient/1052'));
    }

    public function test_deleting_a_claim_also_deletes_its_adjudication(): void
    {
        $response = ['resourceType' => 'ClaimResponse', 'id' => '9', 'request' => ['reference' => 'Claim/8']];
        $this->fakeFhir([
            'GET /Claim/8' => ['resourceType' => 'Claim', 'id' => '8', 'status' => 'active'],
            'GET /Claim?_id=8' => ['resourceType' => 'Bundle', 'entry' => [['resource' => $response, 'search' => ['mode' => 'include']]]],
            'POST /fhir' => ['resourceType' => 'Bundle', 'type' => 'transaction-response'],
        ]);
        $this->signInInsurer()->delete('/records/Claim/8')->assertRedirect(route('claims.index'));

        $tx = $this->sentWith('POST', '/fhir')[0][3];
        $this->assertSame('transaction', $tx['type']);
        $this->assertSame(['Claim/8', 'ClaimResponse/9'], array_map(fn ($e) => $e['request']['url'], $tx['entry']));
        $this->assertSame(['DELETE', 'DELETE'], array_map(fn ($e) => $e['request']['method'], $tx['entry']));
    }

    public function test_shared_provider_only_changed_by_admin_or_the_insurer_that_added_it(): void
    {
        $other = ['resourceType' => 'Practitioner', 'id' => '1114', 'name' => [['family' => 'Lee']]];
        $mine = ['resourceType' => 'Practitioner', 'id' => '2000', 'name' => [['family' => 'Diaz']],
            'meta' => ['tag' => [['system' => 'urn:fhir-portal:created-by', 'code' => self::INSURER]]]];
        $this->fakeFhir(['GET /Practitioner/1114' => $other, 'GET /Practitioner/2000' => $mine]);

        $this->signInInsurer()->get('/providers/1114/edit')->assertForbidden();
        $this->signInInsurer()->post('/records/Practitioner/1114/status', ['enable' => '0'])->assertForbidden();
        $this->signInInsurer()->get('/providers/2000/edit')->assertOk()->assertSee('Save provider');
        $this->signIn(['fhir-admin', 'fhir-user'])->get('/providers/1114/edit')->assertOk();
        $this->signInInsurer()->get('/providers/1114')->assertOk()->assertSee('Add to my network')
            ->assertSee('Only platform administrators, or the insurance company that added it');
    }

    public function test_new_provider_is_tagged_and_put_in_the_insurers_network(): void
    {
        $this->fakeFhir();
        $this->signInInsurer()->post('/providers', ['prefix' => 'Dr.', 'given' => 'Eva', 'family' => 'Ortiz', 'npi' => '1234567893'])
            ->assertRedirect(route('directory.provider', 'new1'));

        $practitioner = $this->sentWith('POST', '/Practitioner')[0][3];
        $this->assertSame(['system' => 'http://hl7.org/fhir/sid/us-npi', 'value' => '1234567893'], $practitioner['identifier'][0]);
        $this->assertSame(self::INSURER, $practitioner['meta']['tag'][0]['code']);
        $role = $this->sentWith('POST', '/PractitionerRole')[0][3];
        $this->assertSame('Practitioner/new1', $role['practitioner']['reference']);
        $this->assertSame(self::INSURER, $role['organization']['reference']);
        $this->assertSame('network-provider', $role['code'][0]['coding'][0]['code']);
    }

    public function test_coverage_costs_are_written_the_way_the_adjudicator_reads_them(): void
    {
        $this->fakeFhir(['GET /Patient/1052' => $this->patient]);
        $this->signInInsurer()->post('/coverages', [
            'patient' => '1052', 'payor' => '1109', 'subscriber_id' => 'BCX999', 'plan_type' => 'PPO', 'relationship' => 'self',
            'start' => '2026-01-01', 'end' => '2026-12-31', 'copay' => '25', 'copay_percent' => '20', 'plan_name' => 'Gold',
        ])->assertRedirect(route('patients.show', '1052'));

        $c = $this->sentWith('POST', '/Coverage')[0][3];
        $this->assertSame('active', $c['status']);
        $this->assertSame('Patient/1052', $c['beneficiary']['reference']);
        $this->assertSame('Patient/1052', $c['subscriber']['reference']);
        $this->assertSame('Organization/1109', $c['payor'][0]['reference']);
        $this->assertEquals(['value' => 25, 'currency' => 'USD'], $c['costToBeneficiary'][0]['valueMoney']);
        $this->assertSame('copaypct', $c['costToBeneficiary'][1]['type']['coding'][0]['code']);
        $this->assertEquals(20, $c['costToBeneficiary'][1]['valueQuantity']['value']);
    }

    public function test_correcting_a_claim_links_the_original_and_cancels_it(): void
    {
        $original = ['resourceType' => 'Claim', 'id' => '8', 'status' => 'active', 'patient' => ['reference' => 'Patient/1052']];
        $this->fakeFhir([
            'GET /Coverage/1133' => ['resourceType' => 'Coverage', 'id' => '1133', 'status' => 'active', 'payor' => [['reference' => self::INSURER]]],
            'GET /Claim/8' => $original,
            'POST /Claim/$submit' => ['resourceType' => 'ClaimResponse', 'id' => '20', 'outcome' => 'complete', 'request' => ['reference' => 'Claim/19']],
        ]);
        $this->signIn(['fhir-user'])->post('/claims', $this->claimForm() + ['correct' => '8'])->assertForbidden();

        $this->signInInsurer()->post('/claims', $this->claimForm() + ['correct' => '8'])->assertRedirect(route('claims.show', '19'));
        $claim = $this->sentWith('POST', '/Claim/$submit')[0][3]['parameter'][0]['resource'];
        $this->assertSame('Claim/8', $claim['related'][0]['claim']['reference']);
        $this->assertSame('prior', $claim['related'][0]['relationship']['coding'][0]['code']);
        $this->assertSame('cancelled', $this->sentWith('PUT', '/Claim/8')[0][3]['status']);
    }

    private function claimForm(): array
    {
        return ['patient' => '1052', 'coverage' => '1133', 'provider' => '1116', 'use' => 'claim', 'type' => 'professional',
            'priority' => 'normal', 'service_date' => '2026-12-01',
            'items' => [['code' => '99213', 'description' => 'Office visit', 'quantity' => 1, 'unit_price' => 150]]];
    }
}
