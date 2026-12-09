<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Support;

/**
 * Moves simple form fields in and out of FHIR elements. Edits change only the parts a form shows and keep
 * everything else in the resource (other telecoms, extra names, identifiers, extensions).
 */
class FhirForm
{
    /** First value of a telecom system ("phone", "email"). */
    public static function telecom(?array $resource, string $system): ?string
    {
        foreach ($resource['telecom'] ?? [] as $t) {
            if (($t['system'] ?? null) === $system) {
                return $t['value'] ?? null;
            }
        }

        return null;
    }

    /** Replaces the first phone and email (or removes them when empty), keeps other telecoms. */
    public static function withTelecom(array $resource, ?string $phone, ?string $email): array
    {
        $wanted = array_filter(['phone' => $phone, 'email' => $email], fn ($v) => $v !== null && trim($v) !== '');
        $out = [];
        $done = [];
        foreach ($resource['telecom'] ?? [] as $t) {
            $system = $t['system'] ?? null;
            if (in_array($system, ['phone', 'email'], true) && ! isset($done[$system])) {
                $done[$system] = true;
                if (isset($wanted[$system])) {
                    $t['value'] = trim($wanted[$system]);
                    $out[] = $t;
                }

                continue;
            }
            $out[] = $t;
        }
        foreach ($wanted as $system => $value) {
            if (! isset($done[$system])) {
                $out[] = ['system' => $system, 'value' => trim($value)] + ($system === 'phone' ? ['use' => 'work'] : []);
            }
        }
        if ($out) {
            $resource['telecom'] = $out;
        } else {
            unset($resource['telecom']);
        }

        return $resource;
    }

    /** ['line' => ..., 'city' => ..., 'state' => ..., 'postalCode' => ...] of the first address. */
    public static function address(?array $resource): array
    {
        $a = $resource['address'][0] ?? [];

        return ['line' => implode(', ', $a['line'] ?? []), 'city' => $a['city'] ?? '', 'state' => $a['state'] ?? '', 'postalCode' => $a['postalCode'] ?? ''];
    }

    public static function withAddress(array $resource, array $data): array
    {
        $a = $resource['address'][0] ?? [];
        $line = trim((string) ($data['address_line'] ?? ''));
        $a['line'] = $line !== '' ? [$line] : null;
        foreach (['city' => 'city', 'state' => 'state', 'postalCode' => 'postal_code'] as $el => $field) {
            $v = trim((string) ($data[$field] ?? ''));
            $a[$el] = $v !== '' ? $v : null;
        }
        $a = array_filter($a, fn ($v) => $v !== null);
        $hasContent = array_intersect_key($a, array_flip(['line', 'city', 'state', 'postalCode'])) !== [];
        if ($hasContent) {
            $resource['address'][0] = $a;
        } elseif (isset($resource['address'])) {
            array_shift($resource['address']);
            if (! $resource['address']) {
                unset($resource['address']);
            }
        }

        return $resource;
    }

    /** First HumanName as form parts. */
    public static function name(?array $resource): array
    {
        $n = $resource['name'][0] ?? [];

        return ['prefix' => implode(' ', $n['prefix'] ?? []), 'given' => implode(' ', $n['given'] ?? []), 'family' => $n['family'] ?? ''];
    }

    public static function withName(array $resource, array $data): array
    {
        $n = $resource['name'][0] ?? ['use' => 'official'];
        unset($n['text']); // would hide the edited parts
        $n['family'] = trim($data['family']);
        $n['given'] = array_values(array_filter(preg_split('/\s+/', trim((string) ($data['given'] ?? ''))) ?: []));
        if (array_key_exists('prefix', $data)) {
            $prefix = trim((string) $data['prefix']);
            if ($prefix !== '') {
                $n['prefix'] = [$prefix];
            } else {
                unset($n['prefix']);
            }
        }
        if (! $n['given']) {
            unset($n['given']);
        }
        $resource['name'][0] = $n;

        return $resource;
    }

    /** Sets (or removes) the identifier of one system, keeping the others. */
    public static function withIdentifier(array $resource, string $system, ?string $value): array
    {
        $value = $value !== null ? trim($value) : '';
        $ids = array_values(array_filter($resource['identifier'] ?? [], fn ($i) => ($i['system'] ?? null) !== $system));
        if ($value !== '') {
            $ids[] = ['system' => $system, 'value' => $value];
        }
        if ($ids) {
            $resource['identifier'] = $ids;
        } else {
            unset($resource['identifier']);
        }

        return $resource;
    }

    public static function contactRules(): array
    {
        return [
            'phone' => ['nullable', 'string', 'max:40'],
            'email' => ['nullable', 'email', 'max:120'],
            'address_line' => ['nullable', 'string', 'max:200'],
            'city' => ['nullable', 'string', 'max:80'],
            'state' => ['nullable', 'string', 'max:40'],
            'postal_code' => ['nullable', 'string', 'max:20'],
        ];
    }
}
