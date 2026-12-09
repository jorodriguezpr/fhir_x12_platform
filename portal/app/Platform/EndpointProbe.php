<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Platform;

/**
 * Which certificate does an app actually present? Opens a TLS connection to its public address (the certificate
 * is read, not trusted or verified) so the screen can show whether every app switched to the installed one.
 */
class EndpointProbe
{
    /** @return array{url: string, ok: bool, fingerprint?: string, notAfter?: string, subject?: string, error?: string} */
    public static function probe(string $url, int $timeout = 5): array
    {
        if (parse_url($url, PHP_URL_SCHEME) !== 'https') {
            return ['url' => $url, 'ok' => false, 'error' => 'not served over HTTPS'];
        }
        $host = (string) parse_url($url, PHP_URL_HOST);
        $port = PlatformSettings::port($url);
        $context = stream_context_create(['ssl' => [
            'capture_peer_cert' => true, 'verify_peer' => false, 'verify_peer_name' => false,
            'allow_self_signed' => true, 'SNI_enabled' => true, 'peer_name' => trim($host, '[]'),
        ]]);
        $errno = 0;
        $errstr = '';
        $socket = @stream_socket_client("ssl://{$host}:{$port}", $errno, $errstr, $timeout, STREAM_CLIENT_CONNECT, $context);
        if ($socket === false) {
            return ['url' => $url, 'ok' => false, 'error' => $errstr !== '' ? $errstr : 'no TLS connection'];
        }
        $cert = stream_context_get_params($socket)['options']['ssl']['peer_certificate'] ?? null;
        fclose($socket);
        if ($cert === null || ! openssl_x509_export($cert, $pem)) {
            return ['url' => $url, 'ok' => false, 'error' => 'no certificate presented'];
        }
        $info = CertificateStore::describe($pem);

        return ['url' => $url, 'ok' => true, 'fingerprint' => $info['fingerprint'], 'notAfter' => $info['notAfter'],
            'subject' => $info['subject']];
    }
}
