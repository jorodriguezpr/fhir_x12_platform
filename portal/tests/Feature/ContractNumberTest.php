<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use Illuminate\Http\Client\Request;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

/** The patient's contract number (contractNo) and searching eligibility checks by contract or record number. */
class ContractNumberTest extends TestCase
{
    private const CONTRACT = 'urn:fhir-portal:contract';

    private const RECORD = 'urn:fhir-portal:patient';

    /** Requests the portal sent to the FHIR server: [method, path, decoded query, body]. */
    private array $sent = [];

    private array $patient = ['resourceType' => 'Patient', 'id' => '1052', 'active' => true,
        'identifier' => [['system' => 'urn:payerdb:patient', 'value' => '1052'], ['system' => self::CONTRACT, 'value' => 'CT-10045'],
            ['system' => self::RECORD, 'value' => 'MRN-77']],
        'name' => [['family' => 'Smith', 'given' => ['John']]], 'birthDate' => '1980-03-20', 'gender' => 'male'];

    private function fakeFhir(): void
    {
        Http::fake(function (Request $request) {
            $path = parse_url($request->url(), PHP_URL_PATH);
            $query = urldecode((string) parse_url($request->url(), PHP_URL_QUERY));
            $this->sent[] = [$request->method(), $path, $query, $request->data()];
            if ($request->method() === 'GET' && str_ends_with($path, '/Patient/1052')) {
                return Http::response($this->patient);
            }
            // patient search: by identifier (contract / record number) or by name
            if ($request->method() === 'GET' && str_ends_with($path, '/Patient')) {
                $hit = (str_contains($query, 'identifier=') && (str_contains($query, self::CONTRACT.'|CT-10045') || str_contains($query, self::RECORD.'|MRN-77')))
                    || str_contains($query, 'name=Smith');

                return Http::response(self::bundle($hit ? [$this->patient] : []));
            }
            // coverage search by member ID (the server's subscriber-id parameter), or the list's member-ID lookup by _id
            if ($request->method() === 'GET' && str_ends_with($path, '/Coverage')) {
                $coverage = ['resourceType' => 'Coverage', 'id' => 'c1', 'status' => 'active', 'subscriberId' => 'MBR-555',
                    'beneficiary' => ['reference' => 'Patient/1052']];
                $hit = str_contains($query, 'subscriber-id=MBR-555') || str_contains($query, '_id=c1');

                $bundle = self::bundle($hit ? [$coverage] : []);
                if ($hit && str_contains($query, '_include=Coverage:beneficiary')) {
                    $bundle['entry'][] = ['resource' => $this->patient, 'search' => ['mode' => 'include']];
                }

                return Http::response($bundle);
            }
            if ($request->method() === 'GET' && str_ends_with($path, '/CoverageEligibilityResponse')) {
                $hit = str_contains($query, 'patient=Patient/1052') || ! str_contains($query, 'patient=');
                $response = ['resourceType' => 'CoverageEligibilityResponse', 'id' => 'e1', 'status' => 'active', 'outcome' => 'complete',
                    'created' => '2026-12-01T10:00:00Z', 'patient' => ['reference' => 'Patient/1052'], 'insurer' => ['reference' => 'Organization/1109'],
                    'insurance' => [['inforce' => true, 'coverage' => ['reference' => 'Coverage/c1']]]];
                $bundle = self::bundle($hit ? [$response] : []);
                if ($hit) {
                    $bundle['entry'][] = ['resource' => $this->patient, 'search' => ['mode' => 'include']];
                }

                return Http::response($bundle);
            }
            if ($request->method() === 'GET') {
                return Http::response(self::bundle([]));
            }

            return Http::response($request->data() + ['id' => '1052']);
        });
    }

    private function lastQuery(string $suffix): string
    {
        foreach (array_reverse($this->sent) as [$method, $path, $query]) {
            if ($method === 'GET' && str_ends_with($path, $suffix)) {
                return $query;
            }
        }

        return '';
    }

    public function test_contract_number_is_saved_next_to_the_record_number(): void
    {
        $this->fakeFhir();
        $this->signIn(['fhir-insurer', 'fhir-user'], null, ['insurer' => 'Organization/1109'])->put('/patients/1052', [
            'given' => 'John', 'family' => 'Smith', 'birth_date' => '1980-03-20', 'gender' => 'male',
            'record_number' => 'MRN-77', 'contract_number' => 'CT-20000',
        ])->assertRedirect('/patients/1052');

        $put = array_values(array_filter($this->sent, fn ($s) => $s[0] === 'PUT'))[0][3];
        $ids = collect($put['identifier'])->pluck('value', 'system')->all();
        $this->assertCount(3, $ids);
        $this->assertSame('CT-20000', $ids[self::CONTRACT]);
        $this->assertSame('MRN-77', $ids[self::RECORD]);
        $this->assertSame('1052', $ids['urn:payerdb:patient'], 'other identifiers are kept');
    }

    public function test_empty_contract_number_removes_it(): void
    {
        $this->fakeFhir();
        $this->signIn(['fhir-insurer', 'fhir-user'], null, ['insurer' => 'Organization/1109'])->put('/patients/1052', [
            'given' => 'John', 'family' => 'Smith', 'birth_date' => '1980-03-20', 'gender' => 'male', 'record_number' => 'MRN-77',
        ])->assertRedirect('/patients/1052');

        $put = array_values(array_filter($this->sent, fn ($s) => $s[0] === 'PUT'))[0][3];
        $this->assertNotContains(self::CONTRACT, array_column($put['identifier'], 'system'));
    }

    public function test_patient_page_labels_the_numbers(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/patients/1052')->assertOk()
            ->assertSeeInOrder(['Contract number', 'CT-10045'])->assertSeeInOrder(['Record number', 'MRN-77']);
        $this->signIn(['fhir-insurer', 'fhir-user'], null, ['insurer' => 'Organization/1109'])->get('/patients/1052/edit')->assertOk()
            ->assertSee('name="contract_number" value="CT-10045"', false);
    }

    /** All GET queries sent for one resource type. */
    private function queries(string $suffix): array
    {
        return array_values(array_map(fn ($s) => $s[2], array_filter($this->sent, fn ($s) => $s[0] === 'GET' && str_ends_with($s[1], $suffix))));
    }

    public function test_eligibility_search_by_contract_number(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/eligibility?by=contract&q=CT-10045')->assertOk()
            ->assertSee('Smith')->assertSee('CT-10045')->assertSee('MRN-77')->assertSee('MBR-555');
        $this->assertSame(['identifier='.self::CONTRACT.'|CT-10045&_elements=id&_count=101'], $this->queries('/Patient'));
        $this->assertStringContainsString('patient=Patient/1052', $this->lastQuery('/CoverageEligibilityResponse'));
        $this->assertNotContains(true, array_map(fn ($q) => str_contains($q, 'subscriber-id'), $this->queries('/Coverage')), 'no member-ID search');
    }

    public function test_eligibility_search_by_record_number(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/eligibility?by=record&q=MRN-77')->assertOk()->assertSee('Smith');
        $this->assertSame(['identifier='.self::RECORD.'|MRN-77&_elements=id&_count=101'], $this->queries('/Patient'));
    }

    public function test_eligibility_search_by_name(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/eligibility?by=name&q=Smith')->assertOk()->assertSee('Smith')->assertSee('patient name');
        $this->assertSame(['name=Smith&_elements=id&_count=101'], $this->queries('/Patient'));
        $this->assertStringContainsString('patient=Patient/1052', $this->lastQuery('/CoverageEligibilityResponse'));
    }

    public function test_eligibility_search_by_member_id(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/eligibility?by=member&q=MBR-555')->assertOk()->assertSee('Smith')->assertSee('MBR-555');
        $this->assertSame([], $this->queries('/Patient'));
        $this->assertSame('subscriber-id=MBR-555&_elements=beneficiary&_count=101', $this->queries('/Coverage')[0]);
        $this->assertStringContainsString('patient=Patient/1052', $this->lastQuery('/CoverageEligibilityResponse'));
    }

    public function test_eligibility_search_any_tries_everything(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/eligibility?q=MBR-555')->assertOk()->assertSee('Smith');
        $patientQueries = $this->queries('/Patient');
        $this->assertContains('identifier='.self::CONTRACT.'|MBR-555,'.self::RECORD.'|MBR-555&_elements=id&_count=101', $patientQueries);
        $this->assertContains('name=MBR-555&_elements=id&_count=101', $patientQueries);
        $this->assertSame('subscriber-id=MBR-555&_elements=beneficiary&_count=101', $this->queries('/Coverage')[0]);
    }

    public function test_patient_list_finds_member_id(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/patients?q=MBR-555')->assertOk()->assertSee('/patients/1052', false);
    }

    public function test_list_parameters_are_repeated_not_indexed(): void
    {
        $this->assertSame('_include=A%3Apatient&_include=A%3Ainsurer&_count=5',
            \App\Services\FhirClient::query(['_include' => ['A:patient', 'A:insurer'], '_count' => 5]));

        $this->fakeFhir();
        $this->signIn()->get('/eligibility')->assertOk();
        $query = $this->lastQuery('/CoverageEligibilityResponse');
        $this->assertStringContainsString('_include=CoverageEligibilityResponse:patient&_include=CoverageEligibilityResponse:insurer', $query);
        $this->assertStringNotContainsString('_include[', $query);
    }

    public function test_eligibility_search_with_no_match_and_bad_input(): void
    {
        $this->fakeFhir();
        $this->signIn()->get('/eligibility?by=contract&q=NOPE-1')->assertOk()->assertSee('No eligibility checks found for that search.');
        $this->assertSame([], $this->queries('/CoverageEligibilityResponse'), 'no patient matched: no eligibility search at all');
        $this->signIn()->get('/eligibility?by=name&q='.urlencode("María O'Neil"))->assertOk();
        $this->signIn()->from('/eligibility')->get('/eligibility?q='.urlencode('x|y'))->assertRedirect('/eligibility')->assertSessionHasErrors('q');
        $this->signIn()->from('/eligibility')->get('/eligibility?by=other&q=1')->assertSessionHasErrors('by');
    }
}
