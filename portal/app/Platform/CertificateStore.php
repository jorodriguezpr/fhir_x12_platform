<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Platform;

use OpenSSLAsymmetricKey;
use OpenSSLCertificate;
use RuntimeException;

/**
 * The platform's TLS certificate (certs/current in the platform folder). The FHIR server and the X12 gateway
 * (Spring SSL bundles with reload-on-update) and Keycloak (https-certificates-reload-period) watch these files and
 * switch to a replaced certificate by themselves; IIS / Apache / nginx serving the portal use the same files (or
 * certificate.pfx).
 *
 *   fullchain.pem     the server certificate followed by its intermediate certificates
 *   privkey.pem       its private key (unencrypted PEM: protect the folder)
 *   certificate.pfx   the same as PKCS#12, password in the secret tls.pfxPassword
 *   certificate.json  summary (subject, names, dates, fingerprint, who installed it)
 */
class CertificateStore
{
    public function __construct(private readonly PlatformSettings $settings)
    {
    }

    private function home(): PlatformHome
    {
        return $this->settings->home();
    }

    // ------------------------------------------------------------------ reading

    /** The installed certificate, or null. */
    public function current(): ?array
    {
        $chain = $this->home()->read('certs/current/fullchain.pem');
        if ($chain === null) {
            return null;
        }
        $pems = self::splitPem($chain);
        $info = self::describe($pems[0]);
        $meta = $this->home()->readJson('certs/current/certificate.json') ?? [];

        return $info + ['chainLength' => count($pems), 'installedAt' => $meta['installedAt'] ?? null,
            'installedBy' => $meta['installedBy'] ?? null];
    }

    /** Earlier certificates, newest first: [id, subject, notAfter, fingerprint, replacedAt]. */
    public function history(): array
    {
        $dir = $this->home()->path('certs/history');
        if (! is_dir($dir)) {
            return [];
        }
        $out = [];
        foreach (array_reverse(scandir($dir) ?: []) as $id) {
            if (! preg_match('/^\d{8}-\d{6}(-\d+)?$/', $id)) {
                continue;
            }
            $pem = $this->home()->read("certs/history/{$id}/fullchain.pem");
            if ($pem !== null) {
                $out[] = ['id' => $id] + self::describe(self::splitPem($pem)[0]);
            }
        }

        return $out;
    }

    /** Facts about one certificate (PEM). */
    public static function describe(string $pem): array
    {
        $x = openssl_x509_read($pem);
        if ($x === false) {
            throw new RuntimeException('Not a certificate.');
        }
        $p = openssl_x509_parse($x, false);
        $names = [];
        foreach (explode(',', (string) ($p['extensions']['subjectAltName'] ?? '')) as $alt) {
            $alt = trim($alt);
            if (preg_match('/^(DNS|IP Address):\s*(.+)$/i', $alt, $m)) {
                $names[] = strtolower(trim($m[2]));
            }
        }
        $notAfter = (int) $p['validTo_time_t'];
        $key = openssl_pkey_get_details(openssl_pkey_get_public($x)) ?: [];

        return [
            'subject' => $p['subject']['commonName'] ?? self::dn($p['subject'] ?? []),
            'names' => $names,
            'issuer' => $p['issuer']['commonName'] ?? ($p['issuer']['organizationName'] ?? self::dn($p['issuer'] ?? [])),
            'notBefore' => gmdate('Y-m-d\TH:i:s\Z', (int) $p['validFrom_time_t']),
            'notAfter' => gmdate('Y-m-d\TH:i:s\Z', $notAfter),
            'daysLeft' => (int) floor(($notAfter - time()) / 86400),
            'fingerprint' => strtoupper(implode(':', str_split((string) openssl_x509_fingerprint($x, 'sha256'), 2))),
            'serial' => $p['serialNumberHex'] ?? ($p['serialNumber'] ?? ''),
            'selfSigned' => self::dn($p['subject'] ?? []) === self::dn($p['issuer'] ?? []),
            'keyType' => match ($key['type'] ?? null) { OPENSSL_KEYTYPE_RSA => 'RSA', OPENSSL_KEYTYPE_EC => 'EC', default => 'other' },
            'keyBits' => (int) ($key['bits'] ?? 0),
        ];
    }

    private static function dn(array $parts): string
    {
        $out = [];
        foreach ($parts as $k => $v) {
            $out[] = $k.'='.(is_array($v) ? implode('+', $v) : $v);
        }

        return implode(', ', $out);
    }

    /** @return list<string> the PEM certificates in a text, in order */
    public static function splitPem(string $text): array
    {
        preg_match_all('/-----BEGIN CERTIFICATE-----.+?-----END CERTIFICATE-----/s', $text, $m);

        return array_map(fn ($c) => $c."\n", $m[0]);
    }

    // ------------------------------------------------------------------ an uploaded certificate

    /**
     * Reads a .pfx / .p12 (with its password) or PEM text (certificate, optional intermediates, private key,
     * which may be encrypted with $password).
     *
     * @return array{leaf: string, chain: list<string>, key: OpenSSLAsymmetricKey}
     */
    public static function read(string $data, ?string $password): array
    {
        if (str_contains($data, '-----BEGIN')) {
            $pems = self::splitPem($data);
            if ($pems === []) {
                throw new RuntimeException('No certificate found in the PEM text.');
            }
            if (! preg_match('/-----BEGIN (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----.+?-----END (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----/s', $data, $m)) {
                throw new RuntimeException('No private key found: add the key (-----BEGIN PRIVATE KEY-----) to the PEM text or file.');
            }
            $key = openssl_pkey_get_private($m[0], (string) $password);
            if ($key === false) {
                throw new RuntimeException('The private key cannot be read (wrong password?).');
            }

            return ['leaf' => $pems[0], 'chain' => array_slice($pems, 1), 'key' => $key];
        }
        $p12 = [];
        if (! openssl_pkcs12_read($data, $p12, (string) $password)) {
            throw new RuntimeException('The .pfx file cannot be opened (wrong password, or not a PKCS#12 file).');
        }
        $key = openssl_pkey_get_private($p12['pkey']);
        if ($key === false) {
            throw new RuntimeException('The .pfx file has no private key.');
        }
        $chain = array_map(fn ($c) => self::splitPem($c)[0] ?? $c, $p12['extracerts'] ?? []);

        return ['leaf' => $p12['cert'], 'chain' => self::orderChain($p12['cert'], $chain), 'key' => $key];
    }

    /** Intermediates in issuing order (a .pfx often lists them in any order); unrelated certificates are dropped. */
    private static function orderChain(string $leaf, array $chain): array
    {
        $ordered = [];
        $current = openssl_x509_parse($leaf, false);
        while ($chain) {
            $next = null;
            foreach ($chain as $i => $c) {
                $p = openssl_x509_parse($c, false);
                if (self::dn($p['subject']) === self::dn($current['issuer']) && self::dn($current['subject']) !== self::dn($current['issuer'])) {
                    $next = $i;
                    break;
                }
            }
            if ($next === null) {
                break;
            }
            $ordered[] = $chain[$next];
            $current = openssl_x509_parse($chain[$next], false);
            unset($chain[$next]);
        }

        return $ordered;
    }

    /**
     * @return array{errors: list<string>, warnings: list<string>, info: array}
     */
    public function check(string $leaf, array $chain, OpenSSLAsymmetricKey $key): array
    {
        $errors = [];
        $warnings = [];
        $info = self::describe($leaf);
        $x = openssl_x509_read($leaf);
        if (! openssl_x509_check_private_key($x, $key)) {
            $errors[] = 'The private key does not belong to this certificate.';
        }
        if (strtotime($info['notBefore']) > time() + 300) {
            $errors[] = 'The certificate is not valid yet (from '.substr($info['notBefore'], 0, 10).').';
        }
        if ($info['daysLeft'] < 0) {
            $errors[] = 'The certificate has expired ('.substr($info['notAfter'], 0, 10).').';
        } elseif ($info['daysLeft'] < (int) $this->settings->get('tls.warnDays', 30)) {
            $warnings[] = "The certificate expires in {$info['daysLeft']} days.";
        }
        if ($info['keyType'] === 'RSA' && $info['keyBits'] < 2048) {
            $errors[] = "The RSA key has {$info['keyBits']} bits; at least 2048 are required.";
        }
        foreach ($this->settings->publicHosts() as $host) {
            if (! self::covers($info['names'], $host)) {
                $errors[] = "The certificate does not cover {$host} (it is for: ".($info['names'] ? implode(', ', $info['names']) : $info['subject']).').';
            }
        }
        $previous = $x;
        foreach ($chain as $i => $c) {
            $cx = openssl_x509_read($c);
            if ($cx === false || openssl_x509_verify($previous, openssl_pkey_get_public($cx)) !== 1) {
                $errors[] = 'Certificate '.($i + 2).' of the chain did not issue the one before it (wrong order or unrelated certificate).';
                break;
            }
            $previous = $cx;
        }
        if ($info['selfSigned']) {
            $warnings[] = 'Self-signed: browsers and partner systems will not trust it. Use it for testing only.';
        } elseif ($chain === []) {
            $warnings[] = 'No intermediate certificates included: some clients may not trust it. Upload the full chain (or a .pfx with it).';
        }

        return ['errors' => $errors, 'warnings' => $warnings, 'info' => $info];
    }

    /** Does a certificate with these names (DNS and IP entries) cover $host? A wildcard covers one label. */
    public static function covers(array $names, string $host): bool
    {
        $host = strtolower(trim($host, '[]'));
        foreach ($names as $n) {
            if ($n === $host) {
                return true;
            }
            if (str_starts_with($n, '*.') && substr_count($host, '.') >= 2
                && substr($host, strpos($host, '.')) === substr($n, 1)) {
                return true;
            }
        }

        return false;
    }

    // ------------------------------------------------------------------ installing

    /** Installs a checked certificate; the current one goes to certs/history first. Returns its facts. */
    public function install(string $leaf, array $chain, OpenSSLAsymmetricKey $key, string $user): array
    {
        $check = $this->check($leaf, $chain, $key);
        if ($check['errors']) {
            throw new RuntimeException(implode(' ', $check['errors']));
        }

        return $this->home()->locked(function () use ($leaf, $chain, $key, $user, $check) {
            $this->archiveCurrent();
            $this->writeCurrent($leaf, $chain, $key, $user);
            $this->home()->audit($user, 'certificate installed',
                $check['info']['subject'].' until '.substr($check['info']['notAfter'], 0, 10).' '.$check['info']['fingerprint']);

            return $check['info'];
        });
    }

    /** Puts an earlier certificate back (the current one is kept in the history too). */
    public function restore(string $id, string $user): array
    {
        if (! preg_match('/^\d{8}-\d{6}(-\d+)?$/', $id)) {
            throw new RuntimeException('Unknown certificate.');
        }
        $pem = $this->home()->read("certs/history/{$id}/fullchain.pem");
        $keyPem = $this->home()->read("certs/history/{$id}/privkey.pem");
        if ($pem === null || $keyPem === null) {
            throw new RuntimeException('That certificate is no longer in the history.');
        }
        $pems = self::splitPem($pem);
        $key = openssl_pkey_get_private($keyPem);

        return $this->home()->locked(function () use ($pems, $key, $user, $id) {
            $this->archiveCurrent();
            $this->writeCurrent($pems[0], array_slice($pems, 1), $key, $user);
            $info = self::describe($pems[0]);
            $this->home()->audit($user, 'certificate restored', "{$id}: {$info['subject']} {$info['fingerprint']}");

            return $info;
        });
    }

    private function archiveCurrent(): void
    {
        $current = $this->home()->path('certs/current');
        if (! is_file($current.'/fullchain.pem')) {
            return;
        }
        $id = gmdate('Ymd-His');
        $n = 1;
        while (is_dir($this->home()->path("certs/history/{$id}"))) {
            $id = gmdate('Ymd-His').'-'.(++$n);
        }
        $target = $this->home()->ensure("certs/history/{$id}");
        foreach (['fullchain.pem', 'privkey.pem', 'certificate.json'] as $f) {
            if (is_file("{$current}/{$f}")) {
                copy("{$current}/{$f}", "{$target}/{$f}");
                @chmod("{$target}/{$f}", 0600);
            }
        }
    }

    private function writeCurrent(string $leaf, array $chain, OpenSSLAsymmetricKey $key, string $user): void
    {
        if (! openssl_pkey_export($key, $keyPem, null, ['config' => self::opensslConfig()])) {
            throw new RuntimeException('The private key cannot be exported.');
        }
        $pfxPassword = bin2hex(random_bytes(16));
        if (! openssl_pkcs12_export($leaf, $pfx, $key, $pfxPassword, ['extracerts' => $chain, 'friendly_name' => 'FHIR platform'])) {
            throw new RuntimeException('The .pfx copy cannot be created.');
        }
        $info = self::describe($leaf);
        // key first, chain last: the apps wait until both files are quiet before they reload
        $this->home()->write('certs/current/privkey.pem', $keyPem);
        $this->home()->write('certs/current/certificate.pfx', $pfx);
        $this->settings->setSecret('tls.pfxPassword', $pfxPassword, $user);
        $this->home()->writeJson('certs/current/certificate.json', $info + [
            'installedAt' => gmdate('Y-m-d\TH:i:s\Z'), 'installedBy' => $user]);
        $this->home()->write('certs/current/fullchain.pem', $leaf.implode('', $chain));
    }

    /**
     * A minimal OpenSSL configuration file: PHP on Windows needs one for key export and key creation when
     * OPENSSL_CONF is not set.
     */
    public static function opensslConfig(): string
    {
        $file = sys_get_temp_dir().'/fhir-platform-openssl.cnf';
        if (! is_file($file)) {
            file_put_contents($file, "[req]
distinguished_name = dn
[dn]
");
        }

        return $file;
    }

    // ------------------------------------------------------------------ self-signed (testing)

    /**
     * A self-signed certificate for the public host names (testing only).
     *
     * @return array{leaf: string, chain: list<string>, key: OpenSSLAsymmetricKey}
     */
    public static function selfSigned(array $hosts, int $days = 365): array
    {
        $hosts = array_values(array_unique(array_filter(array_map('strtolower', $hosts))));
        if ($hosts === []) {
            throw new RuntimeException('No host names to put in the certificate.');
        }
        $alt = implode(',', array_map(fn ($h) => filter_var($h, FILTER_VALIDATE_IP) ? "IP:{$h}" : "DNS:{$h}", $hosts));
        if (in_array('localhost', $hosts, true) && ! in_array('127.0.0.1', $hosts, true)) {
            $alt .= ',IP:127.0.0.1';
        }
        $cnf = tempnam(sys_get_temp_dir(), 'fhircert');
        file_put_contents($cnf, "[req]\ndistinguished_name = dn\nprompt = no\n[dn]\nCN = {$hosts[0]}\n"
            ."[v3]\nsubjectAltName = {$alt}\nbasicConstraints = critical, CA:FALSE\n"
            ."keyUsage = critical, digitalSignature, keyEncipherment\nextendedKeyUsage = serverAuth\n");
        try {
            $options = ['config' => $cnf, 'private_key_type' => OPENSSL_KEYTYPE_RSA, 'private_key_bits' => 2048,
                'digest_alg' => 'sha256', 'x509_extensions' => 'v3'];
            $key = openssl_pkey_new($options);
            $csr = $key ? openssl_csr_new(['commonName' => $hosts[0], 'organizationName' => 'FHIR platform (self-signed)'], $key, $options) : false;
            $cert = $csr ? openssl_csr_sign($csr, null, $key, $days, $options, random_int(1, PHP_INT_MAX)) : false;
            if (! $cert instanceof OpenSSLCertificate || ! openssl_x509_export($cert, $pem)) {
                throw new RuntimeException('The self-signed certificate could not be created: '.openssl_error_string());
            }
        } finally {
            @unlink($cnf);
        }

        return ['leaf' => $pem, 'chain' => [], 'key' => $key];
    }
}
