<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Support;

use Carbon\Carbon;

/** Turns FHIR R4 JSON elements into short, readable text for the pages. */
class Fhir
{
    public static function name(?array $resource): string
    {
        if (! $resource) {
            return '—';
        }
        if (isset($resource['name']) && is_string($resource['name'])) {
            return $resource['name']; // Organization
        }
        $n = $resource['name'][0] ?? null;
        if (! $n) {
            return ($resource['resourceType'] ?? '').'/'.($resource['id'] ?? '');
        }
        if (! empty($n['text'])) {
            return $n['text'];
        }

        return trim(implode(' ', array_merge($n['prefix'] ?? [], $n['given'] ?? [], [$n['family'] ?? ''])));
    }

    /** "Patient/1052" -> "1052" */
    public static function id(?string $reference): ?string
    {
        if (! $reference) {
            return null;
        }
        $parts = explode('/', $reference);

        return end($parts) ?: null;
    }

    public static function code(?array $concept): string
    {
        if (! $concept) {
            return '—';
        }
        if (! empty($concept['text'])) {
            return $concept['text'];
        }
        $c = $concept['coding'][0] ?? [];

        return $c['display'] ?? $c['code'] ?? '—';
    }

    public static function money(?array $money): string
    {
        if (! $money || ! isset($money['value'])) {
            return '—';
        }

        return number_format((float) $money['value'], 2).' '.($money['currency'] ?? '');
    }

    public static function date(?string $value, bool $withTime = false): string
    {
        if (! $value) {
            return '—';
        }
        try {
            return Carbon::parse($value)->format($withTime ? 'Y-m-d H:i' : 'Y-m-d');
        } catch (\Throwable) {
            return $value;
        }
    }

    public static function period(?array $period): string
    {
        if (! $period) {
            return '—';
        }

        return self::date($period['start'] ?? null).' → '.self::date($period['end'] ?? null);
    }

    public static function identifier(?array $resource, ?string $systemPrefix = null): ?string
    {
        foreach ($resource['identifier'] ?? [] as $i) {
            if ($systemPrefix === null || str_starts_with($i['system'] ?? '', $systemPrefix)) {
                return $i['value'] ?? null;
            }
        }

        return null;
    }

    /** Whether a Coverage is active and its period contains the date (today by default). */
    public static function coverageInForce(array $coverage, ?string $on = null): bool
    {
        if (($coverage['status'] ?? null) !== 'active') {
            return false;
        }
        $day = $on ? Carbon::parse($on)->startOfDay() : Carbon::today();
        $start = $coverage['period']['start'] ?? null;
        $end = $coverage['period']['end'] ?? null;
        if ($start && $day->lt(Carbon::parse($start)->startOfDay())) {
            return false;
        }
        if ($end && $day->gt(Carbon::parse($end)->startOfDay())) {
            return false;
        }

        return true;
    }

    /** Tailwind classes for a status / outcome badge. */
    public static function badge(?string $value): string
    {
        return match ($value) {
            'active', 'complete', 'in-force', 'final', 'paid', 'match', 'success' =>
                'bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-400/30',
            'partial', 'queued', 'draft', 'pending', 'warning', 'running' =>
                'bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-400/30',
            'error', 'cancelled', 'entered-in-error', 'not-in-force', 'mismatch', 'failed' =>
                'bg-rose-50 text-rose-700 ring-rose-600/20 dark:bg-rose-500/10 dark:text-rose-300 dark:ring-rose-400/30',
            default =>
                'bg-slate-50 text-slate-600 ring-slate-500/20 dark:bg-slate-500/10 dark:text-slate-300 dark:ring-slate-400/30',
        };
    }

    /** Amount of a ClaimResponse total by adjudication category (submitted, benefit, copay, ...). */
    public static function total(array $claimResponse, string $category): ?float
    {
        foreach ($claimResponse['total'] ?? [] as $t) {
            if (($t['category']['coding'][0]['code'] ?? null) === $category) {
                return (float) ($t['amount']['value'] ?? 0);
            }
        }

        return null;
    }
}
