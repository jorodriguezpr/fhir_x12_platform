<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use App\Support\EligibilityFeeds;
use Illuminate\Http\Client\Request;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

/** Administration page: eligibility feeds (status, Run now, schedule). */
class EligibilityFeedAdminTest extends TestCase
{
    private const ADMIN = ['fhir-admin', 'fhir-user'];

    private function feedStatus(): array
    {
        return ['resourceType' => 'Parameters', 'parameter' => [
            ['name' => 'source', 'part' => [
                ['name' => 'name', 'valueString' => 'sample-payer'],
                ['name' => 'insurer', 'valueString' => 'urn:fhir-portal:payer-id|990000001'],
                ['name' => 'table', 'valueString' => 'dbo.eligibility_member'],
                ['name' => 'maxEndPercent', 'valueInteger' => 20],
                ['name' => 'running', 'valueBoolean' => false],
                ['name' => 'queued', 'valueBoolean' => false],
                ['name' => 'insurerName', 'valueString' => 'Sample Payer'],
                ['name' => 'schedule', 'valueString' => '0 30 2 * * *'],
                ['name' => 'lastRun', 'valueDateTime' => '2026-12-08T02:30:00-04:00'],
                ['name' => 'nextRun', 'valueDateTime' => '2026-12-09T02:30:00-04:00'],
            ]],
            ['name' => 'run', 'part' => [
                ['name' => 'source', 'valueString' => 'sample-payer'],
                ['name' => 'trigger', 'valueString' => 'scheduled'],
                ['name' => 'user', 'valueString' => 'scheduler'],
                ['name' => 'start', 'valueDateTime' => '2026-12-08T02:30:00-04:00'],
                ['name' => 'outcome', 'valueString' => 'warning'],
                ['name' => 'message', 'valueString' => '1 row(s) could not be applied'],
                ['name' => 'rows', 'valueInteger' => 6],
                ['name' => 'patientsCreated', 'valueInteger' => 4],
                ['name' => 'coveragesCreated', 'valueInteger' => 5],
                ['name' => 'rejected', 'valueInteger' => 1],
                ['name' => 'error', 'valueString' => 'Member EF1000099: first_name is empty'],
            ]],
        ]];
    }

    private function fakeFhir(): void
    {
        Http::fake(function (Request $request) {
            $path = (string) parse_url($request->url(), PHP_URL_PATH);

            return match (true) {
                str_ends_with($path, '/metadata') => Http::response(['resourceType' => 'CapabilityStatement', 'fhirVersion' => '4.0.1']),
                str_ends_with($path, '/smart-configuration') => Http::response(['issuer' => 'http://localhost:8180/realms/fhir']),
                str_ends_with($path, '/$eligibility-feed-status') => Http::response($this->feedStatus()),
                str_ends_with($path, '/$eligibility-feed-run') => Http::response(['resourceType' => 'Parameters', 'parameter' => [
                    ['name' => 'started', 'valueBoolean' => true], ['name' => 'message', 'valueString' => 'The sync has started']]]),
                str_ends_with($path, '/$eligibility-feed-schedule') => Http::response(['resourceType' => 'Parameters', 'parameter' => []]),
                default => Http::response(['resourceType' => 'Bundle', 'type' => 'searchset', 'total' => 0]),
            };
        });
    }

    private static function parameter(Request $request, string $name): ?string
    {
        foreach ($request->data()['parameter'] ?? [] as $p) {
            if ($p['name'] === $name) {
                return $p['valueString'] ?? null;
            }
        }

        return null;
    }

    public function test_admin_page_lists_feeds_and_runs(): void
    {
        $this->fakeFhir();
        $this->signIn(self::ADMIN)->get('/admin')->assertOk()
            ->assertSee('Eligibility feeds')->assertSee('sample-payer')->assertSee('Sample Payer')
            ->assertSee('Daily at 02:30')->assertSee('Recent runs')->assertSee('4 new')
            ->assertSee('1 rejected')->assertSee('Member EF1000099: first_name is empty');
    }

    public function test_run_now_starts_a_sync_and_says_who_asked(): void
    {
        $this->fakeFhir();
        $this->signIn(self::ADMIN)->post('/admin/feeds/sample-payer/run')
            ->assertRedirect(route('admin.index'))->assertSessionHas('status');
        Http::assertSent(fn (Request $r) => str_ends_with($r->url(), '/$eligibility-feed-run')
            && self::parameter($r, 'source') === 'sample-payer' && self::parameter($r, 'requestedBy') === 'tester');
    }

    public function test_daily_schedule_becomes_a_cron_expression(): void
    {
        $this->fakeFhir();
        $this->signIn(self::ADMIN)->post('/admin/feeds/sample-payer/schedule', ['choice' => 'daily', 'time' => '03:45'])
            ->assertRedirect(route('admin.index'))->assertSessionHas('status', 'Schedule of sample-payer: Daily at 03:45.');
        Http::assertSent(fn (Request $r) => str_ends_with($r->url(), '/$eligibility-feed-schedule')
            && self::parameter($r, 'schedule') === '0 45 3 * * *');
    }

    public function test_manual_only_sends_no_schedule(): void
    {
        $this->fakeFhir();
        $this->signIn(self::ADMIN)->post('/admin/feeds/sample-payer/schedule', ['choice' => 'manual'])->assertRedirect(route('admin.index'));
        Http::assertSent(fn (Request $r) => str_ends_with($r->url(), '/$eligibility-feed-schedule')
            && self::parameter($r, 'source') === 'sample-payer' && self::parameter($r, 'schedule') === null);
    }

    public function test_daily_needs_a_time(): void
    {
        $this->fakeFhir();
        $this->signIn(self::ADMIN)->from('/admin')->post('/admin/feeds/sample-payer/schedule', ['choice' => 'daily'])
            ->assertRedirect('/admin')->assertSessionHasErrors('time');
        Http::assertNotSent(fn (Request $r) => str_ends_with($r->url(), '/$eligibility-feed-schedule'));
    }

    public function test_only_administrators(): void
    {
        $this->fakeFhir();
        $this->signIn(['fhir-user'])->post('/admin/feeds/sample-payer/run')->assertForbidden();
        $this->signIn(['fhir-user'])->post('/admin/feeds/sample-payer/schedule', ['choice' => 'hourly'])->assertForbidden();
        Http::assertNotSent(fn (Request $r) => str_contains($r->url(), 'eligibility-feed'));
    }

    public function test_schedule_choices_round_trip(): void
    {
        $this->assertSame('', EligibilityFeeds::cron('manual', null));
        $this->assertSame('0 0 * * * *', EligibilityFeeds::cron('hourly', null));
        $this->assertSame('0 5 22 * * *', EligibilityFeeds::cron('daily', '22:05'));
        $this->assertNull(EligibilityFeeds::cron('daily', '25:00'));
        $this->assertSame('daily', EligibilityFeeds::describe('0 5 22 * * *')['choice']);
        $this->assertSame('22:05', EligibilityFeeds::describe('0 5 22 * * *')['time']);
        $this->assertSame('every15', EligibilityFeeds::describe('0 */15 * * * *')['choice']);
        $this->assertSame('manual', EligibilityFeeds::describe('')['choice']);
        $this->assertSame('custom', EligibilityFeeds::describe('0 0 1 * * MON')['choice']);
    }
}
