<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Services;

use Illuminate\Http\Client\PendingRequest;
use Illuminate\Http\Client\Response;
use Illuminate\Support\Facades\Http;

/**
 * Minimal FHIR R4 REST client. Speaks only the standard API (read, search, create, operations),
 * with the signed-in user's access token, so the server applies that user's SMART scopes.
 */
class FhirClient
{
    public function __construct(
        private readonly string $baseUrl,
        private readonly ?string $accessToken,
        private readonly int $timeout = 30,
    ) {
    }

    public function read(string $type, string $id): array
    {
        return $this->send('get', $type.'/'.rawurlencode($id));
    }

    /** GET [base]/{type}?{params}. Returns the searchset Bundle. */
    public function search(string $type, array $params = []): array
    {
        return $this->send('get', $type, $params);
    }

    /** The resources of a searchset Bundle (entries with search.mode = match unless $includeIncluded). */
    public static function resources(array $bundle, ?string $type = null, bool $includeIncluded = false): array
    {
        $out = [];
        foreach ($bundle['entry'] ?? [] as $entry) {
            $resource = $entry['resource'] ?? null;
            if (! $resource) {
                continue;
            }
            if (! $includeIncluded && ($entry['search']['mode'] ?? 'match') !== 'match') {
                continue;
            }
            if ($type && ($resource['resourceType'] ?? null) !== $type) {
                continue;
            }
            $out[] = $resource;
        }

        return $out;
    }

    /** Included resources of a Bundle, by "Type/id". */
    public static function included(array $bundle): array
    {
        $out = [];
        foreach ($bundle['entry'] ?? [] as $entry) {
            $r = $entry['resource'] ?? null;
            if ($r && isset($r['resourceType'], $r['id'])) {
                $out[$r['resourceType'].'/'.$r['id']] = $r;
            }
        }

        return $out;
    }

    public function count(string $type, array $params = []): int
    {
        return (int) ($this->search($type, $params + ['_summary' => 'count'])['total'] ?? 0);
    }

    public function create(array $resource): array
    {
        return $this->send('post', $resource['resourceType'], [], $resource);
    }

    /** PUT [base]/{type}/{id}: replaces the resource (the caller sends the whole resource). */
    public function update(array $resource): array
    {
        return $this->send('put', $resource['resourceType'].'/'.rawurlencode($resource['id']), [], $resource);
    }

    /** DELETE [base]/{type}/{id}. The server refuses (409) while other resources still reference it. */
    public function delete(string $type, string $id): void
    {
        $this->send('delete', $type.'/'.rawurlencode($id));
    }

    /** POST [base] with a transaction Bundle: all entries succeed together or none does. */
    public function transaction(array $entries): array
    {
        // the FHIR base itself ("" would add a trailing slash)
        return $this->send('post', rtrim($this->baseUrl, '/'), [], ['resourceType' => 'Bundle', 'type' => 'transaction', 'entry' => $entries]);
    }

    /** POST [base]/{type}/${name} with a Parameters body whose "resource" part is the given resource. */
    public function submit(string $type, array $resource, string $operation = '$submit'): array
    {
        return $this->send('post', $type.'/'.$operation, [], [
            'resourceType' => 'Parameters',
            'parameter' => [['name' => 'resource', 'resource' => $resource]],
        ]);
    }

    /** POST [base]/${name} (server-level operation). */
    public function serverOperation(string $operation, array $parameters = []): array
    {
        return $this->send('post', $operation, [], ['resourceType' => 'Parameters', 'parameter' => $parameters]);
    }

    private function http(): PendingRequest
    {
        $request = Http::baseUrl($this->baseUrl)
            ->timeout($this->timeout)
            ->accept('application/fhir+json')
            // HAPI reuses an identical search's results for up to a minute by default; staff must see a claim
            // or payment they just recorded, so always ask for a fresh search.
            ->withHeaders(['Content-Type' => 'application/fhir+json', 'Cache-Control' => 'no-cache']);

        return $this->accessToken ? $request->withToken($this->accessToken) : $request;
    }

    /**
     * FHIR query string: a list value repeats the parameter (_include=A&_include=B), as FHIR expects;
     * PHP's default would send _include[0]=A&_include[1]=B, which the server ignores.
     */
    public static function query(array $params): string
    {
        $parts = [];
        foreach ($params as $name => $value) {
            foreach ((array) $value as $v) {
                $parts[] = rawurlencode((string) $name).'='.rawurlencode(is_bool($v) ? ($v ? 'true' : 'false') : (string) $v);
            }
        }

        return implode('&', $parts);
    }

    private function send(string $method, string $path, array $query = [], ?array $body = null): array
    {
        $request = $this->http();
        /** @var Response $response */
        $response = match ($method) {
            'get' => $request->get($query ? $path.'?'.self::query($query) : $path),
            'post' => $request->withBody(json_encode($body, JSON_UNESCAPED_SLASHES), 'application/fhir+json')->post($path),
            'put' => $request->withBody(json_encode($body, JSON_UNESCAPED_SLASHES), 'application/fhir+json')->put($path),
            'delete' => $request->delete($path),
        };

        if ($response->successful()) {
            return $response->json() ?? [];
        }

        throw FhirException::fromResponse($response);
    }
}
