<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Console\Commands;

use App\Platform\CertificateStore;
use App\Platform\PlatformSettings;
use Illuminate\Console\Command;
use RuntimeException;

/**
 * The platform certificate from the command line (for renewal tools such as win-acme or certbot):
 *
 *   php artisan platform:certificate show
 *   php artisan platform:certificate install C:\certs\site.pfx            (asks for the .pfx password)
 *   php artisan platform:certificate install fullchain.pem --key=privkey.pem
 *   php artisan platform:certificate self-signed
 *   php artisan platform:certificate history
 *   php artisan platform:certificate restore 20261208-213000
 *
 * The same checks as the Certificate page; the apps pick up an installed certificate within about a minute.
 * The password can also come from the PLATFORM_CERT_PASSWORD environment variable (for unattended renewals).
 */
class PlatformCertificateCommand extends Command
{
    protected $signature = 'platform:certificate {action : show, install, self-signed, history or restore}
        {file? : the .pfx/.p12 or PEM file to install, or the id to restore}
        {--key= : PEM private key file (when it is not in the certificate file)}
        {--password= : .pfx or key password (better: PLATFORM_CERT_PASSWORD, or leave out to be asked)}
        {--user=command line : name recorded in the change log}';

    protected $description = 'Shows, installs or restores the TLS certificate of the FHIR platform';

    public function handle(): int
    {
        $settings = PlatformSettings::fromConfig();
        if ($settings === null) {
            $this->error('PLATFORM_HOME is not set in .env.');

            return self::FAILURE;
        }
        $store = new CertificateStore($settings);
        $user = (string) $this->option('user');
        try {
            switch ($this->argument('action')) {
                case 'show':
                    $c = $store->current();
                    if ($c === null) {
                        $this->info('No certificate installed.');
                    } else {
                        $this->table(['', ''], [['For', implode(', ', $c['names'] ?: [$c['subject']])], ['Issued by', $c['issuer']],
                            ['Valid until', $c['notAfter'].' ('.$c['daysLeft'].' days)'], ['Fingerprint', $c['fingerprint']],
                            ['Installed', ($c['installedAt'] ?? '').' by '.($c['installedBy'] ?? '')]]);
                    }
                    break;
                case 'install':
                    $file = (string) $this->argument('file');
                    if (! is_file($file)) {
                        throw new RuntimeException("File not found: {$file}");
                    }
                    $data = (string) file_get_contents($file);
                    if ($this->option('key')) {
                        $data .= "\n".file_get_contents((string) $this->option('key'));
                    }
                    $password = $this->option('password') ?? (getenv('PLATFORM_CERT_PASSWORD') ?: null);
                    if ($password === null && ! str_contains($data, '-----BEGIN') && $this->input->isInteractive()) {
                        $password = (string) $this->secret('Password of the .pfx file');
                    }
                    $read = CertificateStore::read($data, $password);
                    $check = $store->check($read['leaf'], $read['chain'], $read['key']);
                    foreach ($check['errors'] as $e) {
                        $this->error($e);
                    }
                    if ($check['errors']) {
                        return self::FAILURE;
                    }
                    $info = $store->install($read['leaf'], $read['chain'], $read['key'], $user);
                    $this->report($info, $check['warnings']);
                    break;
                case 'self-signed':
                    $c = CertificateStore::selfSigned($settings->publicHosts());
                    $check = $store->check($c['leaf'], [], $c['key']);
                    $this->report($store->install($c['leaf'], [], $c['key'], $user), $check['warnings']);
                    break;
                case 'history':
                    $this->table(['Id', 'For', 'Valid until', 'Fingerprint'], array_map(fn ($h) => [$h['id'],
                        implode(', ', $h['names'] ?: [$h['subject']]), substr($h['notAfter'], 0, 10), substr($h['fingerprint'], 0, 23).'…'],
                        $store->history()));
                    break;
                case 'restore':
                    $this->report($store->restore((string) $this->argument('file'), $user), []);
                    break;
                default:
                    $this->error('Unknown action; use show, install, self-signed, history or restore.');

                    return self::FAILURE;
            }
        } catch (RuntimeException $e) {
            $this->error($e->getMessage());

            return self::FAILURE;
        }

        return self::SUCCESS;
    }

    private function report(array $info, array $warnings): void
    {
        $this->info('Installed: '.implode(', ', $info['names'] ?: [$info['subject']]).' until '.substr($info['notAfter'], 0, 10));
        $this->line('Fingerprint '.$info['fingerprint']);
        foreach ($warnings as $w) {
            $this->warn($w);
        }
        $this->line('The FHIR server, the X12 gateway and Keycloak switch to it within about a minute.');
    }
}
