<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Platform;

use RuntimeException;

/**
 * The shared platform folder (PLATFORM_HOME):
 *
 *   platform.key            encryption key of secrets.json (32 random bytes, base64)
 *   settings.json           settings every app reads (addresses, TLS, CORS ...)
 *   secrets.json            passwords, each encrypted with AES-256-GCM
 *   certs/current/          fullchain.pem, privkey.pem, certificate.pfx, certificate.json
 *   certs/history/<time>/   earlier certificates (restorable)
 *   status/<app>.json       written by each app when it starts (what it loaded)
 *   audit.log               who changed what (no secret values)
 *
 * Files are replaced atomically (written next to the target, then renamed), under one lock.
 */
class PlatformHome
{
    public function __construct(private readonly string $root)
    {
    }

    public static function fromConfig(): ?self
    {
        $home = config('platform.home');

        return $home ? new self(rtrim(str_replace('\\', '/', $home), '/')) : null;
    }

    public function root(): string
    {
        return $this->root;
    }

    public function path(string $relative = ''): string
    {
        return $relative === '' ? $this->root : $this->root.'/'.ltrim($relative, '/');
    }

    public function ensure(string $relativeDir = ''): string
    {
        $dir = $this->path($relativeDir);
        if (! is_dir($dir) && ! @mkdir($dir, 0700, true) && ! is_dir($dir)) {
            throw new RuntimeException("The platform folder {$dir} cannot be created.");
        }

        return $dir;
    }

    public function read(string $relative): ?string
    {
        $file = $this->path($relative);

        return is_file($file) ? (string) file_get_contents($file) : null;
    }

    public function readJson(string $relative): ?array
    {
        $text = $this->read($relative);
        if ($text === null) {
            return null;
        }
        $data = json_decode($text, true);
        if (! is_array($data)) {
            throw new RuntimeException("{$relative} in the platform folder is not valid JSON.");
        }

        return $data;
    }

    /** Replaces a file atomically: a reader sees the old or the new content, never a mix. */
    public function write(string $relative, string $content): void
    {
        $file = $this->path($relative);
        $this->ensure(dirname($relative) === '.' ? '' : dirname($relative));
        $tmp = $file.'.tmp-'.bin2hex(random_bytes(4));
        if (file_put_contents($tmp, $content, LOCK_EX) === false) {
            throw new RuntimeException("{$relative} cannot be written in the platform folder.");
        }
        @chmod($tmp, 0600);
        if (! @rename($tmp, $file)) {
            // Windows: rename over an open file can fail; retry once after a short wait
            usleep(200000);
            if (! @rename($tmp, $file)) {
                @unlink($tmp);
                throw new RuntimeException("{$relative} cannot be replaced in the platform folder (is it open in another program?).");
            }
        }
    }

    public function writeJson(string $relative, array $data): void
    {
        $this->write($relative, json_encode($data, JSON_PRETTY_PRINT | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE)."\n");
    }

    /** Runs $work while holding the platform lock, so two administrators cannot overwrite each other's changes. */
    public function locked(callable $work): mixed
    {
        // Re-entrant within this process: a locked change may call another (a second flock would wait forever).
        if ((self::$held[$this->root] ?? 0) > 0) {
            self::$held[$this->root]++;
            try {
                return $work();
            } finally {
                self::$held[$this->root]--;
            }
        }
        $this->ensure();
        $handle = fopen($this->path('.lock'), 'c');
        if ($handle === false || ! flock($handle, LOCK_EX)) {
            throw new RuntimeException('The platform folder is locked by another change; try again.');
        }
        self::$held[$this->root] = 1;
        try {
            return $work();
        } finally {
            self::$held[$this->root] = 0;
            flock($handle, LOCK_UN);
            fclose($handle);
        }
    }

    /** Lock depth per platform folder in this process. */
    private static array $held = [];

    /** One line per change: time, user, what (never secret values). */
    public function audit(string $user, string $action, string $detail = ''): void
    {
        $this->ensure();
        $line = json_encode(['at' => gmdate('Y-m-d\TH:i:s\Z'), 'user' => $user, 'action' => $action, 'detail' => $detail],
            JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE);
        file_put_contents($this->path('audit.log'), $line."\n", FILE_APPEND | LOCK_EX);
    }

    /** The latest audit entries, newest first. */
    public function auditTail(int $count = 20): array
    {
        $text = $this->read('audit.log');
        if ($text === null) {
            return [];
        }
        $lines = array_slice(array_filter(explode("\n", $text)), -$count);

        return array_reverse(array_values(array_filter(array_map(fn ($l) => json_decode($l, true), $lines))));
    }
}
