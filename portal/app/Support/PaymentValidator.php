<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Support;

/**
 * Checks a payment received from a medical plan (FHIR PaymentReconciliation) against what the plan
 * said it would pay (ClaimResponse.payment, or the "benefit" total when no payment is recorded).
 */
class PaymentValidator
{
    /**
     * @param  array  $reconciliation  PaymentReconciliation resource
     * @param  array<string, array>  $claimResponses  ClaimResponse resources by "ClaimResponse/{id}"
     * @return array{lines: list<array>, expected: float, paid: float, status: string, problems: list<string>}
     */
    public static function validate(array $reconciliation, array $claimResponses): array
    {
        $issuer = $reconciliation['paymentIssuer']['reference'] ?? null;
        $lines = [];
        $problems = [];
        $expectedTotal = 0.0;
        $paidTotal = 0.0;

        foreach ($reconciliation['detail'] ?? [] as $i => $detail) {
            $ref = $detail['response']['reference'] ?? null;
            $paid = (float) ($detail['amount']['value'] ?? 0);
            $paidTotal += $paid;
            $response = $ref ? ($claimResponses[$ref] ?? null) : null;
            $line = ['index' => $i + 1, 'response' => $ref, 'claim' => $detail['request']['reference'] ?? null, 'paid' => $paid,
                'expected' => null, 'difference' => null, 'status' => 'unknown', 'note' => null];

            if (! $response) {
                $line['note'] = $ref ? 'Claim response not found' : 'The line names no claim response';
                $problems[] = 'Line '.($i + 1).': '.$line['note'].'.';
            } else {
                $expected = self::expected($response);
                $line['expected'] = $expected;
                $line['claim'] ??= $response['request']['reference'] ?? null;
                if ($expected === null) {
                    $line['status'] = 'mismatch';
                    $line['note'] = 'The claim response promises no payment (outcome: '.($response['outcome'] ?? '?').')';
                } else {
                    $expectedTotal += $expected;
                    $diff = round($paid - $expected, 2);
                    $line['difference'] = $diff;
                    $line['status'] = abs($diff) < 0.005 ? 'match' : 'mismatch';
                    if ($diff < 0) {
                        $line['note'] = 'Underpaid by '.number_format(-$diff, 2);
                    } elseif ($diff > 0) {
                        $line['note'] = 'Overpaid by '.number_format($diff, 2);
                    }
                }
                $insurer = $response['insurer']['reference'] ?? null;
                if ($issuer && $insurer && $issuer !== $insurer) {
                    $line['status'] = 'mismatch';
                    $line['note'] = trim(($line['note'] ? $line['note'].'; ' : '').'paid by a different plan than the one that adjudicated the claim');
                }
                if ($line['status'] === 'mismatch') {
                    $problems[] = 'Line '.($i + 1).': '.$line['note'].'.';
                }
            }
            $lines[] = $line;
        }

        $declared = isset($reconciliation['paymentAmount']['value']) ? (float) $reconciliation['paymentAmount']['value'] : null;
        if ($declared !== null && abs($declared - $paidTotal) >= 0.005) {
            $problems[] = 'The payment amount ('.number_format($declared, 2).') is not the sum of its lines ('.number_format($paidTotal, 2).').';
        }

        return [
            'lines' => $lines,
            'expected' => round($expectedTotal, 2),
            'paid' => round($paidTotal, 2),
            'status' => $problems ? 'mismatch' : 'match',
            'problems' => $problems,
        ];
    }

    /** What the plan said it would pay for this claim response, or null when it pays nothing. */
    public static function expected(array $claimResponse): ?float
    {
        if (($claimResponse['outcome'] ?? null) === 'error' || ($claimResponse['use'] ?? 'claim') !== 'claim') {
            return null;
        }
        if (isset($claimResponse['payment']['amount']['value'])) {
            return (float) $claimResponse['payment']['amount']['value'];
        }

        return Fhir::total($claimResponse, 'benefit');
    }
}
