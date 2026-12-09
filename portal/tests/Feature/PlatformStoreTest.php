<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use App\Platform\CertificateStore;
use App\Platform\PlatformHome;
use App\Platform\PlatformSettings;
use App\Platform\SecretBox;
use App\Platform\SettingsException;
use Illuminate\Support\Facades\File;
use RuntimeException;
use Tests\TestCase;

/** The platform folder: settings, encrypted secrets, certificates. */
class PlatformStoreTest extends TestCase
{
    private string $dir;

    private PlatformSettings $settings;

    protected function setUp(): void
    {
        parent::setUp();
        $this->dir = sys_get_temp_dir().'/platform-test-'.bin2hex(random_bytes(4));
        $this->settings = new PlatformSettings(new PlatformHome($this->dir));
    }

    protected function tearDown(): void
    {
        File::deleteDirectory($this->dir);
        parent::tearDown();
    }

    public function test_secrets_are_encrypted_and_bound_to_their_name(): void
    {
        $this->settings->setSecret('db.password', 'S3cret!', 'admin');
        $this->assertSame('S3cret!', $this->settings->secret('db.password'));
        $raw = file_get_contents($this->dir.'/secrets.json');
        $this->assertStringNotContainsString('S3cret!', $raw);
        $this->assertStringNotContainsString('S3cret!', file_get_contents($this->dir.'/audit.log'));

        $box = SecretBox::forHome(new PlatformHome($this->dir));
        $sealed = json_decode($raw, true)['values']['db.password'];
        $this->expectException(RuntimeException::class);
        $box->decrypt('other.name', $sealed); // moved to another name: refused
    }

    public function test_known_vector_matches_the_java_implementation(): void
    {
        // The same vector is checked by PlatformSecretsTest.java
        $box = new SecretBox(str_repeat("\x01", 32));
        $sealed = ['v' => 1, 'iv' => 'AgICAgICAgICAgIC', 'data' => 'b7OlJSUOoGP1YCysgwLaQZdUx4+7'];
        $this->assertSame('hello', $box->decrypt('test.secret', $sealed));
    }

    public function test_settings_validation_and_revisions(): void
    {
        $this->assertSame(0, $this->settings->all()['revision']);
        $saved = $this->settings->save(['cors' => ['allowedOrigins' => ['http://localhost:8000']]], 'admin', 'CORS');
        $this->assertSame(1, $saved['revision']);
        $this->assertSame(['http://localhost:8000'], $this->settings->get('cors.allowedOrigins'));

        try {
            $this->settings->save(['tls' => ['enabled' => true]], 'admin', 'TLS on');
            $this->fail('http addresses with TLS on must be refused');
        } catch (SettingsException $e) {
            $this->assertArrayHasKey('addresses.fhirServer', $e->errors);
            $this->assertArrayHasKey('addresses.keycloak', $e->errors);
        }
        $this->assertSame(1, $this->settings->all()['revision'], 'nothing saved');

        $ok = $this->settings->save(['tls' => ['enabled' => true], 'addresses' => [
            'fhirServer' => 'https://localhost:9443/fhir', 'keycloak' => 'https://localhost:8543']], 'admin', 'TLS on');
        $this->assertSame(2, $ok['revision']);
        $this->assertSame(['localhost'], $this->settings->publicHosts());
    }

    public function test_self_signed_install_and_restore(): void
    {
        $store = new CertificateStore($this->settings);
        $first = CertificateStore::selfSigned(['localhost']);
        $check = $store->check($first['leaf'], $first['chain'], $first['key']);
        $this->assertSame([], $check['errors']);
        $this->assertStringContainsString('Self-signed', implode(' ', $check['warnings']));
        $this->assertContains('localhost', $check['info']['names']);

        $info = $store->install($first['leaf'], $first['chain'], $first['key'], 'admin');
        $this->assertSame($info['fingerprint'], $store->current()['fingerprint']);
        $this->assertFileExists($this->dir.'/certs/current/privkey.pem');
        $this->assertNotNull($this->settings->secret('tls.pfxPassword'));
        $p12 = [];
        $this->assertTrue(openssl_pkcs12_read(file_get_contents($this->dir.'/certs/current/certificate.pfx'), $p12,
            $this->settings->secret('tls.pfxPassword')));

        $second = CertificateStore::selfSigned(['localhost']);
        $store->install($second['leaf'], [], $second['key'], 'admin');
        $this->assertNotSame($info['fingerprint'], $store->current()['fingerprint']);
        $history = $store->history();
        $this->assertCount(1, $history);
        $this->assertSame($info['fingerprint'], $history[0]['fingerprint']);

        $store->restore($history[0]['id'], 'admin');
        $this->assertSame($info['fingerprint'], $store->current()['fingerprint']);
        $this->assertCount(2, $store->history());
    }

    public function test_wrong_key_and_uncovered_host_are_refused(): void
    {
        $store = new CertificateStore($this->settings);
        $a = CertificateStore::selfSigned(['localhost']);
        $b = CertificateStore::selfSigned(['localhost']);
        $this->assertContains('The private key does not belong to this certificate.', $store->check($a['leaf'], [], $b['key'])['errors']);

        $other = CertificateStore::selfSigned(['portal.example.org']);
        $errors = $store->check($other['leaf'], [], $other['key'])['errors'];
        $this->assertStringContainsString('does not cover localhost', implode(' ', $errors));
        $this->expectException(RuntimeException::class);
        $store->install($other['leaf'], [], $other['key'], 'admin');
    }

    public function test_pfx_and_pem_uploads_are_read(): void
    {
        $c = CertificateStore::selfSigned(['localhost']);
        openssl_pkcs12_export($c['leaf'], $pfx, $c['key'], 'pw');
        $fromPfx = CertificateStore::read($pfx, 'pw');
        $this->assertSame(CertificateStore::describe($c['leaf'])['fingerprint'], CertificateStore::describe($fromPfx['leaf'])['fingerprint']);

        openssl_pkey_export($c['key'], $keyPem, 'keypw', ['config' => CertificateStore::opensslConfig()]);
        $fromPem = CertificateStore::read($c['leaf'].$keyPem, 'keypw');
        $this->assertTrue(openssl_x509_check_private_key($fromPem['leaf'], $fromPem['key']));

        $this->expectException(RuntimeException::class);
        CertificateStore::read($pfx, 'wrong');
    }

    public function test_wildcard_and_exact_names(): void
    {
        $this->assertTrue(CertificateStore::covers(['*.example.org'], 'fhir.example.org'));
        $this->assertFalse(CertificateStore::covers(['*.example.org'], 'a.b.example.org'));
        $this->assertFalse(CertificateStore::covers(['*.example.org'], 'example.org'));
        $this->assertTrue(CertificateStore::covers(['localhost', '127.0.0.1'], 'localhost'));
    }
}
