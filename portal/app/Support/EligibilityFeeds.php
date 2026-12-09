<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Support;

/**
 * Eligibility feeds on the Administration page: reads the FHIR server's $eligibility-feed-status answer and turns
 * the schedule choices of the form into cron expressions (6 fields: second minute hour day month weekday).
 */
class EligibilityFeeds
{
    /** Schedule choices offered in the form => cron expression ('' = manual only). */
    public const PRESETS = [
        'manual' => '',
        'every15' => '0 */15 * * * *',
        'hourly' => '0 0 * * * *',
        'every6' => '0 0 */6 * * *',
    ];

    public const LABELS = [
        'manual' => 'Manual only',
        'every15' => 'Every 15 minutes',
        'hourly' => 'Every hour',
        'every6' => 'Every 6 hours',
        'daily' => 'Daily at',
    ];

    /** @return array{sources: list<array>, runs: list<array>} */
    public static function fromParameters(array $parameters): array
    {
        $sources = [];
        $runs = [];
        foreach ($parameters['parameter'] ?? [] as $p) {
            $row = ['errors' => []];
            foreach ($p['part'] ?? [] as $part) {
                $value = self::value($part);
                if ($part['name'] === 'error') {
                    $row['errors'][] = $value;
                } else {
                    $row[$part['name']] = $value;
                }
            }
            if ($p['name'] === 'source') {
                $row += self::describe($row['schedule'] ?? '');
                $sources[] = $row;
            } elseif ($p['name'] === 'run') {
                $runs[] = $row;
            }
        }

        return ['sources' => $sources, 'runs' => $runs];
    }

    /** The form's choice for a cron expression: ['choice' => ..., 'time' => 'HH:MM', 'label' => ...]. */
    public static function describe(string $cron): array
    {
        $cron = trim($cron);
        $choice = array_search($cron, self::PRESETS, true);
        if ($choice !== false) {
            return ['choice' => $choice, 'time' => '02:00', 'label' => self::LABELS[$choice]];
        }
        if (preg_match('/^0 (\d{1,2}) (\d{1,2}) \* \* \*$/', $cron, $m)) {
            $time = sprintf('%02d:%02d', $m[2], $m[1]);

            return ['choice' => 'daily', 'time' => $time, 'label' => 'Daily at '.$time];
        }

        return ['choice' => 'custom', 'time' => '02:00', 'label' => 'Custom: '.$cron];
    }

    /** Cron expression for the form's choice; null when the choice is not valid. */
    public static function cron(string $choice, ?string $time): ?string
    {
        if (array_key_exists($choice, self::PRESETS)) {
            return self::PRESETS[$choice];
        }
        if ($choice === 'daily' && preg_match('/^([01]\d|2[0-3]):([0-5]\d)$/', (string) $time, $m)) {
            return sprintf('0 %d %d * * *', (int) $m[2], (int) $m[1]);
        }

        return null;
    }

    private static function value(array $part): mixed
    {
        foreach ($part as $key => $value) {
            if (str_starts_with($key, 'value')) {
                return $value;
            }
        }

        return null;
    }
}
