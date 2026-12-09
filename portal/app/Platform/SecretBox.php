<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Platform;

use RuntimeException;

/**
 * Encrypts the platform secrets: AES-256-GCM, a fresh 12-byte nonce per value, the secret's name as additional
 * authenticated data (a value cannot be moved to another name). The 32-byte key is platform.key in the platform
 * folder; the FHIR server and the X12 gateway decrypt with the same format (PlatformSecrets.java):
 *
 *   {"v": 1, "iv": base64(12 bytes), "data": base64(ciphertext || 16-byte tag)}
 *
 * The key file is protected only by the folder's permissions: this keeps passwords out of plain-text files,
 * backups and screens, but anyone who can read the platform folder can decrypt them.
 */
class SecretBox
{
    private const CIPHER = 'aes-256-gcm';

    public function __construct(private readonly string $key)
    {
        if (strlen($key) !== 32) {
            throw new RuntimeException('The platform key must be 32 bytes.');
        }
    }

    /** The key of this platform folder; created on first use. */
    public static function forHome(PlatformHome $home): self
    {
        $encoded = $home->read('platform.key');
        if ($encoded === null) {
            $home->write('platform.key', base64_encode(random_bytes(32))."\n");
            $encoded = $home->read('platform.key');
        }
        $key = base64_decode(trim((string) $encoded), true);
        if ($key === false || strlen($key) !== 32) {
            throw new RuntimeException('platform.key in the platform folder is damaged.');
        }

        return new self($key);
    }

    public function encrypt(string $name, string $plain): array
    {
        $iv = random_bytes(12);
        $tag = '';
        $cipher = openssl_encrypt($plain, self::CIPHER, $this->key, OPENSSL_RAW_DATA, $iv, $tag, $name, 16);
        if ($cipher === false) {
            throw new RuntimeException('The secret could not be encrypted.');
        }

        return ['v' => 1, 'iv' => base64_encode($iv), 'data' => base64_encode($cipher.$tag)];
    }

    public function decrypt(string $name, array $box): string
    {
        $iv = base64_decode((string) ($box['iv'] ?? ''), true);
        $data = base64_decode((string) ($box['data'] ?? ''), true);
        if (($box['v'] ?? null) !== 1 || $iv === false || $data === false || strlen($iv) !== 12 || strlen($data) < 16) {
            throw new RuntimeException("The secret {$name} is not in a known format.");
        }
        $plain = openssl_decrypt(substr($data, 0, -16), self::CIPHER, $this->key, OPENSSL_RAW_DATA, $iv, substr($data, -16), $name);
        if ($plain === false) {
            throw new RuntimeException("The secret {$name} cannot be decrypted (wrong platform key?).");
        }

        return $plain;
    }
}
