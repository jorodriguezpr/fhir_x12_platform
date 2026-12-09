<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Platform;

use RuntimeException;

/**
 * settings.json and secrets.json of the platform folder. Every app reads the same file (the Java apps through
 * PlatformEnvironment, Keycloak through start-keycloak.ps1); every save raises the revision, so each app can say
 * whether it runs with the latest settings (status/<app>.json).
 */
class PlatformSettings
{
    /** Settings of a new platform folder: the development addresses on this server. */
    public const DEFAULTS = [
        'addresses' => [
            // What people and partner systems use. With TLS on, these are https:// addresses on this server's name.
            'portal' => 'http://localhost:8000',
            'fhirServer' => 'http://localhost:8080/fhir',
            'keycloak' => 'http://localhost:8180',
            'gateway' => 'https://localhost:8443/icgrtcore/services/Core',
        ],
        'internal' => [
            // How the apps reach each other on this server (loopback, plain HTTP; never leaves the machine).
            'fhirServer' => 'http://localhost:8080/fhir',
            'keycloak' => 'http://localhost:8180',
        ],
        'realm' => 'fhir',
        'tls' => ['enabled' => false, 'warnDays' => 30],
        'cors' => ['allowedOrigins' => ['*']],
    ];

    private ?SecretBox $box = null;

    public function __construct(private readonly PlatformHome $home)
    {
    }

    public static function fromConfig(): ?self
    {
        $home = PlatformHome::fromConfig();

        return $home ? new self($home) : null;
    }

    public function home(): PlatformHome
    {
        return $this->home;
    }

    /** The settings with defaults for anything not set; includes revision, updatedAt, updatedBy. */
    public function all(): array
    {
        $saved = $this->home->readJson('settings.json') ?? [];

        return array_replace_recursive(self::DEFAULTS + ['revision' => 0, 'updatedAt' => null, 'updatedBy' => null], $saved);
    }

    public function get(string $dotted, mixed $default = null): mixed
    {
        return data_get($this->all(), $dotted, $default);
    }

    /**
     * Applies $changes (nested array, lists replace lists) after validation and saves a new revision.
     *
     * @return array the saved settings
     * @throws SettingsException with field => message when something is wrong
     */
    public function save(array $changes, string $user, string $what): array
    {
        return $this->home->locked(function () use ($changes, $user, $what) {
            $current = $this->all();
            $next = self::merge($current, $changes);
            $errors = self::validate($next);
            if ($errors) {
                throw new SettingsException($errors);
            }
            $next['revision'] = (int) $current['revision'] + 1;
            $next['updatedAt'] = gmdate('Y-m-d\TH:i:s\Z');
            $next['updatedBy'] = $user;
            $this->home->writeJson('settings.json', $next);
            $this->home->audit($user, 'settings', $what.' (revision '.$next['revision'].')');

            return $next;
        });
    }

    /** Recursive merge where a list value replaces the old list instead of being merged into it. */
    private static function merge(array $base, array $changes): array
    {
        foreach ($changes as $key => $value) {
            if (is_array($value) && ! array_is_list($value) && is_array($base[$key] ?? null)) {
                $base[$key] = self::merge($base[$key], $value);
            } else {
                $base[$key] = $value;
            }
        }

        return $base;
    }

    /** @return array<string, string> field => problem */
    public static function validate(array $s): array
    {
        $errors = [];
        foreach (['portal', 'fhirServer', 'keycloak', 'gateway'] as $k) {
            $url = $s['addresses'][$k] ?? '';
            if (! self::isHttpUrl($url)) {
                $errors["addresses.{$k}"] = 'Enter a full http:// or https:// address.';
            } elseif (($s['tls']['enabled'] ?? false) && $k !== 'portal' && parse_url($url, PHP_URL_SCHEME) !== 'https') {
                $errors["addresses.{$k}"] = 'With TLS on, this address must start with https://.';
            }
        }
        if (parse_url((string) ($s['addresses']['gateway'] ?? ''), PHP_URL_SCHEME) === 'http') {
            $errors['addresses.gateway'] = 'The X12 gateway always uses https:// (CAQH CORE requires TLS).';
        }
        foreach (['fhirServer', 'keycloak'] as $k) {
            $url = $s['internal'][$k] ?? '';
            if (! self::isHttpUrl($url) || ! self::isLoopback($url)) {
                $errors["internal.{$k}"] = 'Use an http:// address on this server (localhost or 127.0.0.1).';
            }
        }
        if (($s['tls']['enabled'] ?? false) && ! isset($errors['addresses.fhirServer']) && ! isset($errors['internal.fhirServer'])
            && self::port($s['addresses']['fhirServer']) === self::port($s['internal']['fhirServer'])) {
            $errors['addresses.fhirServer'] = 'With TLS on, the FHIR server needs a different port than its internal address.';
        }
        if (($s['tls']['enabled'] ?? false) && ! isset($errors['addresses.keycloak']) && ! isset($errors['internal.keycloak'])
            && self::port($s['addresses']['keycloak']) === self::port($s['internal']['keycloak'])) {
            $errors['addresses.keycloak'] = 'With TLS on, Keycloak needs a different port than its internal address.';
        }
        if (! preg_match('/^[A-Za-z0-9._-]{1,64}$/', (string) ($s['realm'] ?? ''))) {
            $errors['realm'] = 'Letters, digits, dot, dash or underscore.';
        }
        $days = $s['tls']['warnDays'] ?? null;
        if (! is_int($days) || $days < 1 || $days > 365) {
            $errors['tls.warnDays'] = 'Between 1 and 365 days.';
        }
        $origins = $s['cors']['allowedOrigins'] ?? null;
        if (! is_array($origins) || $origins === []) {
            $errors['cors.allowedOrigins'] = 'At least one origin (or * for any).';
        } else {
            foreach ($origins as $o) {
                if ($o !== '*' && ! preg_match('#^https?://[A-Za-z0-9.-]+(:\d{1,5})?$#', (string) $o)) {
                    $errors['cors.allowedOrigins'] = "'{$o}' is not an origin (scheme://host[:port], no path), or *.";
                    break;
                }
            }
        }

        if (array_key_exists('eligibilityFeeds', $s)) {
            $names = [];
            foreach ((array) $s['eligibilityFeeds'] as $i => $f) {
                foreach (self::feedErrors((array) $f) as $field => $message) {
                    $errors["eligibilityFeeds.{$i}.{$field}"] = $message;
                }
                $name = $f['name'] ?? '';
                if (in_array($name, $names, true)) {
                    $errors["eligibilityFeeds.{$i}.name"] = "There is already a feed named {$name}.";
                }
                $names[] = $name;
            }
        }
        foreach (['fhirDatabase', 'payerDatabase'] as $db) {
            if (isset($s['connections'][$db])) {
                foreach (self::connectionErrors((array) $s['connections'][$db]) as $field => $message) {
                    $errors["connections.{$db}.{$field}"] = $message;
                }
            }
        }

        return $errors;
    }

    /** Problems with one eligibility feed source (field => message). */
    public static function feedErrors(array $f): array
    {
        $errors = [];
        if (! preg_match('/^[a-z0-9][a-z0-9-]{0,39}$/', (string) ($f['name'] ?? ''))) {
            $errors['name'] = 'Lower-case letters, digits and hyphens (up to 40), starting with a letter or digit.';
        }
        $insurer = (string) ($f['insurer'] ?? '');
        if (! preg_match('#^Organization/[A-Za-z0-9.-]{1,64}$#', $insurer) && ! preg_match('/^[^|\s]+\|[^|\s]+$/', $insurer)) {
            $errors['insurer'] = 'Choose the insurance company.';
        }
        if (! preg_match('/^[A-Za-z0-9_]{1,64}(\.[A-Za-z0-9_]{1,64}){0,2}$/', (string) ($f['table'] ?? ''))) {
            $errors['table'] = 'A table or view name, optionally with its schema (dbo.eligibility_member).';
        }
        $pct = $f['maxEndPercent'] ?? null;
        if (! is_int($pct) || $pct < 0 || $pct > 100) {
            $errors['maxEndPercent'] = 'Between 0 and 100.';
        }

        return $errors + self::connectionErrors($f);
    }

    /** Problems with SQL Server connection fields (server, port, database, username). */
    public static function connectionErrors(array $c): array
    {
        $errors = [];
        if (! preg_match('/^[A-Za-z0-9._-]+(\\\\[A-Za-z0-9_$-]+)?$/', (string) ($c['server'] ?? ''))) {
            $errors['server'] = 'A server name or address, optionally with \\INSTANCE.';
        }
        $port = $c['port'] ?? null;
        if ($port !== null && (! is_int($port) || $port < 1 || $port > 65535)) {
            $errors['port'] = 'Between 1 and 65535, or empty.';
        }
        if (! preg_match('/^[A-Za-z0-9_ .-]{1,128}$/', (string) ($c['database'] ?? ''))) {
            $errors['database'] = 'The database name.';
        }
        if (! preg_match('/^[A-Za-z0-9_.@\\\\-]{1,128}$/', (string) ($c['username'] ?? ''))) {
            $errors['username'] = 'The SQL login.';
        }

        return $errors;
    }

    /** Connection fields from a jdbc:sqlserver:// address (for taking over sources from configuration files). */
    public static function parseSqlServerUrl(string $url): array
    {
        $out = ['server' => 'localhost', 'port' => null, 'database' => '', 'encrypt' => true, 'trustServerCertificate' => false];
        if (preg_match('#^jdbc:sqlserver://([^;:]*)(?::(\d+))?(.*)$#i', $url, $m)) {
            $out['server'] = $m[1] !== '' ? $m[1] : 'localhost';
            $out['port'] = isset($m[2]) && $m[2] !== '' ? (int) $m[2] : null;
            foreach (explode(';', $m[3]) as $pair) {
                [$k, $v] = array_pad(explode('=', $pair, 2), 2, '');
                match (strtolower(trim($k))) {
                    'databasename', 'database' => $out['database'] = trim($v),
                    'encrypt' => $out['encrypt'] = strtolower(trim($v)) === 'true',
                    'trustservercertificate' => $out['trustServerCertificate'] = strtolower(trim($v)) === 'true',
                    default => null,
                };
            }
        }

        return $out;
    }

    public static function isHttpUrl(mixed $url): bool
    {
        return is_string($url) && filter_var($url, FILTER_VALIDATE_URL) !== false
            && in_array(parse_url($url, PHP_URL_SCHEME), ['http', 'https'], true) && parse_url($url, PHP_URL_HOST);
    }

    public static function isLoopback(string $url): bool
    {
        return in_array(strtolower((string) parse_url($url, PHP_URL_HOST)), ['localhost', '127.0.0.1', '[::1]', '::1'], true);
    }

    public static function port(string $url): int
    {
        return (int) (parse_url($url, PHP_URL_PORT) ?: (parse_url($url, PHP_URL_SCHEME) === 'https' ? 443 : 80));
    }

    /** Host names in the public addresses: the certificate must cover all of them. */
    public function publicHosts(): array
    {
        return array_values(array_unique(array_map(fn ($u) => strtolower((string) parse_url($u, PHP_URL_HOST)),
            array_values($this->get('addresses')))));
    }

    // ------------------------------------------------------------------ secrets

    private function box(): SecretBox
    {
        return $this->box ??= SecretBox::forHome($this->home);
    }

    /** Names of the secrets that are set (values are never listed). */
    public function secretNames(): array
    {
        return array_keys($this->home->readJson('secrets.json')['values'] ?? []);
    }

    public function hasSecret(string $name): bool
    {
        return in_array($name, $this->secretNames(), true);
    }

    public function secret(string $name): ?string
    {
        $box = $this->home->readJson('secrets.json')['values'][$name] ?? null;

        return $box === null ? null : $this->box()->decrypt($name, $box);
    }

    /** Sets (or with null removes) a secret. The value is never written to the audit log. */
    public function setSecret(string $name, ?string $value, string $user): void
    {
        if (! preg_match('/^[a-z][a-zA-Z0-9.-]{1,80}$/', $name)) {
            throw new RuntimeException("Not a secret name: {$name}");
        }
        $this->home->locked(function () use ($name, $value, $user) {
            $all = $this->home->readJson('secrets.json') ?? ['revision' => 0, 'values' => []];
            if ($value === null) {
                unset($all['values'][$name]);
            } else {
                $all['values'][$name] = $this->box()->encrypt($name, $value) + ['setAt' => gmdate('Y-m-d\TH:i:s\Z'), 'setBy' => $user];
            }
            $all['revision'] = (int) ($all['revision'] ?? 0) + 1;
            $this->home->writeJson('secrets.json', $all);
            $this->home->audit($user, $value === null ? 'secret removed' : 'secret set', $name);
        });
    }

    /** When and by whom a secret was last set (never its value), or null. */
    public function secretInfo(string $name): ?array
    {
        $box = $this->home->readJson('secrets.json')['values'][$name] ?? null;

        return $box === null ? null : ['setAt' => $box['setAt'] ?? null, 'setBy' => $box['setBy'] ?? null];
    }

    public function secretsRevision(): int
    {
        return (int) ($this->home->readJson('secrets.json')['revision'] ?? 0);
    }
}
