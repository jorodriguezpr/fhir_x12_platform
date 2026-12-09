<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use App\Platform\CertificateStore;
use App\Platform\PlatformHome;
use App\Platform\PlatformSettings;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\File;
use Tests\TestCase;

/** Administration → Certificate and Settings. */
class PlatformAdminTest extends TestCase
{
    private const ADMIN = ['fhir-admin', 'fhir-user'];

    private string $dir;

    protected function setUp(): void
    {
        parent::setUp();
        $this->dir = sys_get_temp_dir().'/platform-admin-'.bin2hex(random_bytes(4));
        config(['platform.home' => $this->dir, 'platform.probe_timeout' => 1]);
        // nothing listens on port 1: the endpoint checks fail fast instead of reaching a real app
        (new PlatformSettings(new PlatformHome($this->dir)))->save(['addresses' => [
            'gateway' => 'https://localhost:1/icgrtcore/services/Core']], 'test', 'test setup');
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

    public function test_only_administrators(): void
    {
        $this->signIn(['fhir-user'])->get('/admin/certificate')->assertForbidden();
        $this->signIn(['fhir-user'])->get('/admin/settings')->assertForbidden();
        $this->signIn(['fhir-user'])->post('/admin/certificate/self-signed')->assertForbidden();
        $this->assertNull((new CertificateStore($this->settings()))->current());
    }

    public function test_without_platform_folder_the_pages_explain_the_setup(): void
    {
        config(['platform.home' => null]);
        $this->signIn(self::ADMIN)->get('/admin/certificate')->assertOk()->assertSee('Set up the platform folder');
    }

    public function test_self_signed_certificate_is_installed_and_shown(): void
    {
        $this->signIn(self::ADMIN)->post('/admin/certificate/self-signed')
            ->assertRedirect(route('admin.certificate'))->assertSessionHas('status');
        $current = (new CertificateStore($this->settings()))->current();
        $this->assertSame('tester', $current['installedBy']);
        $this->signIn(self::ADMIN)->get('/admin/certificate')->assertOk()
            ->assertSee('self-signed (testing only)')->assertSee($current['fingerprint']);
    }

    public function test_pfx_upload_is_checked_and_installed_with_history(): void
    {
        $this->signIn(self::ADMIN)->post('/admin/certificate/self-signed');
        $c = CertificateStore::selfSigned(['localhost']);
        openssl_pkcs12_export($c['leaf'], $pfx, $c['key'], 'pfx-pw');
        $file = UploadedFile::fake()->createWithContent('site.pfx', $pfx);

        $this->signIn(self::ADMIN)->post('/admin/certificate', ['certificate' => $file, 'password' => 'wrong'])
            ->assertSessionHasErrors('certificate');
        $this->signIn(self::ADMIN)->post('/admin/certificate', ['certificate' => UploadedFile::fake()->createWithContent('site.pfx', $pfx),
            'password' => 'pfx-pw'])->assertRedirect(route('admin.certificate'))->assertSessionHasNoErrors();

        $store = new CertificateStore($this->settings());
        $this->assertSame(CertificateStore::describe($c['leaf'])['fingerprint'], $store->current()['fingerprint']);
        $this->assertCount(1, $store->history());
        $this->signIn(self::ADMIN)->get('/admin/certificate')->assertOk()->assertSee('Earlier certificates')->assertSee('Restore');
    }

    public function test_certificate_for_other_hosts_is_refused(): void
    {
        $c = CertificateStore::selfSigned(['portal.example.org']);
        openssl_pkcs12_export($c['leaf'], $pfx, $c['key'], 'pw');
        $this->signIn(self::ADMIN)->from('/admin/certificate')->post('/admin/certificate', [
            'certificate' => UploadedFile::fake()->createWithContent('other.pfx', $pfx), 'password' => 'pw'])
            ->assertRedirect('/admin/certificate')->assertSessionHasErrors('certificate');
        $this->assertNull((new CertificateStore($this->settings()))->current());
    }

    public function test_settings_save_and_restart_indicator(): void
    {
        $home = new PlatformHome($this->dir);
        $home->writeJson('status/fhir-server.json', ['app' => 'fhir-server', 'startedAt' => '2026-12-08T10:00:00Z', 'settingsRevision' => 1, 'tls' => false]);
        $this->signIn(self::ADMIN)->get('/admin/settings')->assertOk()->assertSee('up to date')->assertSee('not started with the platform folder yet');

        $form = ['addresses' => ['portal' => 'http://localhost:8000', 'fhirServer' => 'https://localhost:9443/fhir',
            'keycloak' => 'https://localhost:8543', 'gateway' => 'https://localhost:8443/icgrtcore/services/Core'],
            'internal' => ['fhirServer' => 'http://localhost:8080/fhir', 'keycloak' => 'http://localhost:8180'],
            'tls_enabled' => '1', 'warn_days' => '30', 'cors' => "http://localhost:8000\nhttps://app.example.org"];

        $this->signIn(self::ADMIN)->from('/admin/settings')->post('/admin/settings', $form)
            ->assertRedirect('/admin/settings')->assertSessionHasErrors('tls_enabled'); // no certificate yet

        $this->signIn(self::ADMIN)->post('/admin/certificate/self-signed');
        $this->signIn(self::ADMIN)->post('/admin/settings', $form)->assertRedirect(route('admin.settings'))->assertSessionHasNoErrors();
        $s = $this->settings()->all();
        $this->assertTrue($s['tls']['enabled']);
        $this->assertSame(['http://localhost:8000', 'https://app.example.org'], $s['cors']['allowedOrigins']);
        $this->assertSame('tester', $s['updatedBy']);
        $this->signIn(self::ADMIN)->get('/admin/settings')->assertOk()->assertSee('restart to apply revision 2');

        $bad = $form;
        $bad['internal']['fhirServer'] = 'http://fhir.example.org:8080/fhir';
        $this->signIn(self::ADMIN)->from('/admin/settings')->post('/admin/settings', $bad)->assertSessionHasErrors('internal.fhirServer');
    }

    public function test_portal_takes_its_addresses_from_the_platform_settings(): void
    {
        $this->settings()->save(['addresses' => ['portal' => 'https://portal.example.org', 'keycloak' => 'https://auth.example.org']], 'test', 'addresses');
        $this->refreshApplication();
        config(['platform.home' => $this->dir]);
        (new \App\Providers\AppServiceProvider($this->app))->register();
        $this->assertSame('https://auth.example.org/realms/fhir', config('fhir.oidc.issuer'));
        $this->assertSame('http://localhost:8180/realms/fhir', config('fhir.oidc.discovery_base'));
        $this->assertSame('https://portal.example.org/auth/callback', config('fhir.oidc.redirect_uri'));
        $this->assertSame('http://localhost:8080/fhir', config('fhir.base_url'));
    }
}
