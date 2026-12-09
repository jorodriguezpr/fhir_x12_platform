<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use App\Platform\PlatformHome;
use App\Platform\PlatformSettings;
use Illuminate\Http\Client\Request;
use Illuminate\Support\Facades\File;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

/** Administration → Feed sources. */
class FeedSourceAdminTest extends TestCase
{
    private const ADMIN = ['fhir-admin', 'fhir-user'];

    private string $dir;

    private bool $managedOnPortal = true;

    protected function setUp(): void
    {
        parent::setUp();
        $this->dir = sys_get_temp_dir().'/platform-feeds-'.bin2hex(random_bytes(4));
        config(['platform.home' => $this->dir]);
        Http::fake(function (Request $r) {
            $path = (string) parse_url($r->url(), PHP_URL_PATH);

            return match (true) {
                str_ends_with($path, '/Organization') => Http::response(['resourceType' => 'Bundle', 'entry' => [
                    ['resource' => ['resourceType' => 'Organization', 'id' => '501', 'name' => 'Bayshore Health Plan']]]]),
                str_ends_with($path, '/$eligibility-feed-test') => Http::response(['resourceType' => 'Parameters', 'parameter' => [
                    ['name' => 'ok', 'valueBoolean' => true], ['name' => 'message', 'valueString' => 'Connected; the table has the required columns'],
                    ['name' => 'rows', 'valueInteger' => 6], ['name' => 'insurer', 'valueString' => 'Bayshore Health Plan']]]),
                str_ends_with($path, '/$eligibility-feed-status') => Http::response(['resourceType' => 'Parameters', 'parameter' => [
                    ['name' => 'managedOnPortal', 'valueBoolean' => $this->managedOnPortal],
                    ['name' => 'source', 'part' => [['name' => 'name', 'valueString' => 'sample-payer'],
                        ['name' => 'insurer', 'valueString' => 'urn:fhir-portal:payer-id|990000001'], ['name' => 'table', 'valueString' => 'dbo.eligibility_member'],
                        ['name' => 'url', 'valueString' => 'jdbc:sqlserver://localhost:1433;databaseName=EligibilityImportFeed;encrypt=false;trustServerCertificate=true'],
                        ['name' => 'username', 'valueString' => 'reader'], ['name' => 'maxEndPercent', 'valueInteger' => 20], ['name' => 'enabled', 'valueBoolean' => true]]]]]),
                default => Http::response(['resourceType' => 'Bundle', 'entry' => []]),
            };
        });
    }

    protected function tearDown(): void
    {
        File::deleteDirectory($this->dir);
        parent::tearDown();
    }

    private function settings(): PlatformSettings
    {
        return new PlatformSettings(new PlatformHome($this->dir));
    }

    private function form(array $overrides = []): array
    {
        return $overrides + ['name' => 'bayshore', 'insurer' => 'Organization/501', 'server' => 'dbhost\SQL2022', 'port' => '',
            'database' => 'EligibilityImportFeed', 'encrypt' => '1', 'trust_server_certificate' => '0', 'username' => 'eligibility_reader',
            'password' => 'Feed-Pw1', 'table' => 'dbo.eligibility_member', 'max_end_percent' => '20', 'enabled' => '1'];
    }

    public function test_add_edit_toggle_and_remove(): void
    {
        $this->signIn(self::ADMIN)->get('/admin/feed-sources/new')->assertOk()->assertSee('Bayshore Health Plan');
        $this->signIn(self::ADMIN)->post('/admin/feed-sources', $this->form())->assertRedirect(route('admin.feeds.sources'))->assertSessionHasNoErrors();

        $feed = $this->settings()->all()['eligibilityFeeds'][0];
        $this->assertSame(['bayshore', 'dbhost\SQL2022', null, true], [$feed['name'], $feed['server'], $feed['port'], $feed['encrypt']]);
        $this->assertSame('Feed-Pw1', $this->settings()->secret('feed.bayshore.password'));
        $this->assertStringNotContainsString('Feed-Pw1', file_get_contents($this->dir.'/settings.json'));
        $this->signIn(self::ADMIN)->get('/admin/feed-sources')->assertOk()->assertSee('Bayshore Health Plan')->assertDontSee('Feed-Pw1')->assertDontSee('no password');

        // edit without a password keeps it
        $this->signIn(self::ADMIN)->put('/admin/feed-sources/bayshore', $this->form(['name' => null, 'password' => '', 'max_end_percent' => '35']))
            ->assertRedirect(route('admin.feeds.sources'));
        $this->assertSame(35, $this->settings()->all()['eligibilityFeeds'][0]['maxEndPercent']);
        $this->assertSame('Feed-Pw1', $this->settings()->secret('feed.bayshore.password'));

        $this->signIn(self::ADMIN)->post('/admin/feed-sources/bayshore/toggle');
        $this->assertFalse($this->settings()->all()['eligibilityFeeds'][0]['enabled']);

        $this->signIn(self::ADMIN)->delete('/admin/feed-sources/bayshore')->assertRedirect(route('admin.feeds.sources'));
        $this->assertSame([], $this->settings()->all()['eligibilityFeeds']);
        $this->assertNull($this->settings()->secret('feed.bayshore.password'));
    }

    public function test_bad_values_and_duplicates_are_refused(): void
    {
        $this->signIn(self::ADMIN)->from('/admin/feed-sources/new')->post('/admin/feed-sources', $this->form(['name' => 'Bay Shore', 'table' => 'x; DROP TABLE y']))
            ->assertSessionHasErrors(['name', 'table']);
        $this->assertArrayNotHasKey('eligibilityFeeds', $this->settings()->all());

        $this->signIn(self::ADMIN)->post('/admin/feed-sources', $this->form());
        $this->signIn(self::ADMIN)->from('/admin/feed-sources/new')->post('/admin/feed-sources', $this->form())->assertSessionHasErrors('name');
        $this->assertCount(1, $this->settings()->all()['eligibilityFeeds']);
    }

    public function test_connection_test_reports_the_result(): void
    {
        $this->signIn(self::ADMIN)->post('/admin/feed-sources', $this->form());
        $this->signIn(self::ADMIN)->from('/admin/feed-sources')->post('/admin/feed-sources/bayshore/test')
            ->assertSessionHas('status', fn ($s) => str_contains($s, '6 rows') && str_contains($s, 'Bayshore Health Plan'));
        Http::assertSent(fn (Request $r) => str_ends_with($r->url(), '/$eligibility-feed-test'));
    }

    public function test_sources_from_the_configuration_file_can_be_taken_over(): void
    {
        $this->managedOnPortal = false;
        $this->signIn(self::ADMIN)->get('/admin/feed-sources')->assertOk()->assertSee('Manage them on this page');
        $this->signIn(self::ADMIN)->post('/admin/feed-sources/take-over')->assertRedirect(route('admin.feeds.sources'));
        $feed = $this->settings()->all()['eligibilityFeeds'][0];
        $this->assertSame(['sample-payer', 'localhost', 1433, 'EligibilityImportFeed', false, true, 'reader'],
            [$feed['name'], $feed['server'], $feed['port'], $feed['database'], $feed['encrypt'], $feed['trustServerCertificate'], $feed['username']]);
        $this->assertFalse($this->settings()->hasSecret('feed.sample-payer.password'));
    }

    public function test_only_administrators(): void
    {
        $this->signIn(['fhir-user'])->get('/admin/feed-sources')->assertForbidden();
        $this->signIn(['fhir-user'])->post('/admin/feed-sources', $this->form())->assertForbidden();
    }
}
