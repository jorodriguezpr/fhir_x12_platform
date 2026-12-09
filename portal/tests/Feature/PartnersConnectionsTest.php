<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use App\Platform\KeycloakAdmin;
use App\Platform\PlatformHome;
use App\Platform\PlatformSettings;
use Illuminate\Http\Client\Request;
use Illuminate\Support\Facades\File;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

/** Administration → X12 partners and Connections (Keycloak admin API faked). */
class PartnersConnectionsTest extends TestCase
{
    private const ADMIN = ['fhir-admin', 'fhir-user'];

    private const PARTNER = '11111111-2222-3333-4444-555555555555';

    private const STAFF = '99999999-8888-7777-6666-555555555555';

    private string $dir;

    protected function setUp(): void
    {
        parent::setUp();
        $this->dir = sys_get_temp_dir().'/platform-kc-'.bin2hex(random_bytes(4));
        config(['platform.home' => $this->dir]);
        $this->settings()->save(['realm' => 'fhir'], 'test', 'setup');
        Http::fake(function (Request $r) {
            $path = (string) parse_url($r->url(), PHP_URL_PATH);
            $m = $r->method();

            return match (true) {
                str_ends_with($path, '/protocol/openid-connect/token') => Http::response(['access_token' => 'admin-token']),
                $m === 'GET' && str_ends_with($path, '/roles/x12-partner/users') => Http::response([
                    ['id' => self::PARTNER, 'username' => 'clearinghouse-a', 'enabled' => true, 'email' => 'ops@cha.example',
                        'attributes' => ['x12PartnerName' => ['Clearinghouse A']], 'createdTimestamp' => 1765000000000]]),
                $m === 'POST' && str_ends_with($path, '/admin/realms/fhir/users') => Http::response(null, 201),
                $m === 'GET' && str_ends_with($path, '/admin/realms/fhir/users') => Http::response([['id' => self::PARTNER]]),
                $m === 'GET' && str_ends_with($path, '/roles/x12-partner') => Http::response(['id' => 'r1', 'name' => 'x12-partner']),
                str_ends_with($path, '/role-mappings/realm') && $m === 'POST' => Http::response(null, 204),
                str_ends_with($path, self::PARTNER.'/role-mappings/realm') => Http::response([['name' => 'x12-partner']]),
                str_ends_with($path, self::STAFF.'/role-mappings/realm') => Http::response([['name' => 'fhir-user']]),
                str_ends_with($path, '/reset-password') => Http::response(null, 204),
                $m === 'PUT' || $m === 'DELETE' => Http::response(null, 204),
                $m === 'GET' && str_ends_with($path, '/clients') => Http::response([['id' => 'c1', 'clientId' => 'x']]),
                str_ends_with($path, '/clients/c1/client-secret') => Http::response(['type' => 'secret', 'value' => 'rotated-'.substr(md5((string) microtime(true)), 0, 8)]),
                str_ends_with($path, '/$platform-connection-test') => Http::response(['resourceType' => 'Parameters', 'parameter' => [
                    ['name' => 'ok', 'valueBoolean' => true], ['name' => 'message', 'valueString' => 'Connected to Elegibility'],
                    ['name' => 'server', 'valueString' => 'Microsoft SQL Server 16']]]),
                default => Http::response([], 404),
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

    public function test_partners_need_the_setup_first(): void
    {
        $this->signIn(self::ADMIN)->get('/admin/partners')->assertOk()->assertSee('platform:keycloak-setup');
        Http::assertNothingSent();
    }

    public function test_partner_accounts(): void
    {
        $this->settings()->setSecret(KeycloakAdmin::SECRET, 'admin-secret', 'test');
        $this->signIn(self::ADMIN)->get('/admin/partners')->assertOk()->assertSee('clearinghouse-a')->assertSee('Clearinghouse A');

        $this->signIn(self::ADMIN)->post('/admin/partners', ['username' => 'payer-b', 'name' => 'Payer B', 'email' => 'x12@payer-b.example'])
            ->assertRedirect(route('admin.partners'))->assertSessionHas('partner_password', fn ($p) => $p['username'] === 'payer-b' && strlen($p['password']) === 24);
        Http::assertSent(fn (Request $r) => $r->method() === 'POST' && str_ends_with((string) parse_url($r->url(), PHP_URL_PATH), '/users')
            && $r['username'] === 'payer-b' && $r['attributes']['x12PartnerName'] === ['Payer B']);
        Http::assertSent(fn (Request $r) => str_ends_with($r->url(), '/reset-password') && $r['temporary'] === false);
        $this->assertStringContainsString('x12 partner added', file_get_contents($this->dir.'/audit.log'));

        $this->signIn(self::ADMIN)->post('/admin/partners', ['username' => 'Bad Name', 'name' => 'x'])->assertSessionHasErrors('username');

        $this->signIn(self::ADMIN)->post('/admin/partners/'.self::PARTNER.'/toggle', ['username' => 'clearinghouse-a', 'enable' => '0'])
            ->assertSessionHas('status', fn ($s) => str_contains($s, 'within 5 minutes'));
        Http::assertSent(fn (Request $r) => $r->method() === 'PUT' && str_ends_with($r->url(), '/users/'.self::PARTNER) && $r['enabled'] === false);
    }

    public function test_only_partner_accounts_can_be_changed(): void
    {
        $this->settings()->setSecret(KeycloakAdmin::SECRET, 'admin-secret', 'test');
        $this->signIn(self::ADMIN)->from('/admin/partners')->delete('/admin/partners/'.self::STAFF, ['username' => 'staff.demo'])
            ->assertSessionHasErrors('partner');
        Http::assertNotSent(fn (Request $r) => $r->method() === 'DELETE');
        $this->signIn(['fhir-user'])->get('/admin/partners')->assertForbidden();
    }

    public function test_client_secret_rotation(): void
    {
        $this->settings()->setSecret(KeycloakAdmin::SECRET, 'admin-secret', 'test');
        $this->signIn(self::ADMIN)->post('/admin/clients/x12-gateway/rotate')->assertRedirect(route('admin.connections'))->assertSessionHas('status');
        $this->assertStringStartsWith('rotated-', $this->settings()->secret('keycloak.client.x12-gateway'));

        $this->signIn(self::ADMIN)->post('/admin/clients/fhir-system/rotate')
            ->assertSessionHas('client_secret', fn ($s) => $s['client'] === 'fhir-system' && str_starts_with($s['secret'], 'rotated-'));

        $this->signIn(self::ADMIN)->post('/admin/clients/fhir-portal/rotate');
        $rotated = $this->settings()->secret('keycloak.client.fhir-portal');
        (new \App\Providers\AppServiceProvider($this->app))->register();
        $this->assertSame($rotated, config('fhir.oidc.client_secret'), 'the portal uses its rotated secret at once');

        $this->signIn(self::ADMIN)->get('/admin/connections')->assertOk()->assertSee('Last rotated')->assertDontSee($rotated);
    }

    public function test_database_connections(): void
    {
        $form = ['server' => 'localhost', 'port' => '1433', 'database' => 'Elegibility', 'encrypt' => '0', 'trust_server_certificate' => '1',
            'username' => 'payer_reader', 'password' => ''];
        $this->signIn(self::ADMIN)->from('/admin/connections')->post('/admin/connections/payerDatabase', $form)->assertSessionHasErrors('password');

        $this->signIn(self::ADMIN)->post('/admin/connections/payerDatabase', ['password' => 'Payer-Pw1'] + $form)
            ->assertRedirect(route('admin.connections'))->assertSessionHasNoErrors();
        $c = $this->settings()->get('connections.payerDatabase');
        $this->assertSame(['localhost', 1433, 'Elegibility', false, true, 'payer_reader'],
            [$c['server'], $c['port'], $c['database'], $c['encrypt'], $c['trustServerCertificate'], $c['username']]);
        $this->assertSame('Payer-Pw1', $this->settings()->secret('db.payer.password'));

        $this->signIn(self::ADMIN)->from('/admin/connections')->post('/admin/connections/payerDatabase/test')
            ->assertSessionHas('status', fn ($s) => str_contains($s, 'Connected to Elegibility'));

        $this->signIn(self::ADMIN)->delete('/admin/connections/payerDatabase')->assertRedirect(route('admin.connections'));
        $this->assertNull($this->settings()->get('connections.payerDatabase'));
        $this->assertNull($this->settings()->secret('db.payer.password'));

        $this->signIn(self::ADMIN)->from('/admin/connections')->post('/admin/connections/fhirDatabase', ['server' => 'bad server!', 'password' => 'x'] + $form)
            ->assertSessionHasErrors('server');
    }
}
