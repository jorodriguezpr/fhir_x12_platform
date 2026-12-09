<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Unit;

use App\Support\PaymentValidator;
use PHPUnit\Framework\TestCase;

class PaymentValidatorTest extends TestCase
{
    private function response(string $id, float $pay, string $insurer = 'Organization/1', string $outcome = 'complete', string $use = 'claim'): array
    {
        return ['resourceType' => 'ClaimResponse', 'id' => $id, 'outcome' => $outcome, 'use' => $use, 'insurer' => ['reference' => $insurer],
            'request' => ['reference' => 'Claim/c'.$id], 'payment' => ['amount' => ['value' => $pay]]];
    }

    private function rec(array $lines, ?float $declared = null, string $issuer = 'Organization/1'): array
    {
        $detail = array_map(fn ($l) => ['response' => ['reference' => 'ClaimResponse/'.$l[0]], 'amount' => ['value' => $l[1]]], $lines);
        $rec = ['resourceType' => 'PaymentReconciliation', 'paymentIssuer' => ['reference' => $issuer], 'detail' => $detail];
        if ($declared !== null) {
            $rec['paymentAmount'] = ['value' => $declared];
        }

        return $rec;
    }

    public function test_exact_payment_matches(): void
    {
        $r = PaymentValidator::validate($this->rec([['1', 220], ['2', 300]], 520), [
            'ClaimResponse/1' => $this->response('1', 220), 'ClaimResponse/2' => $this->response('2', 300)]);
        $this->assertSame('match', $r['status']);
        $this->assertSame(520.0, $r['paid']);
        $this->assertSame(520.0, $r['expected']);
    }

    public function test_underpayment_is_flagged(): void
    {
        $r = PaymentValidator::validate($this->rec([['1', 200]]), ['ClaimResponse/1' => $this->response('1', 220)]);
        $this->assertSame('mismatch', $r['status']);
        $this->assertSame(-20.0, $r['lines'][0]['difference']);
        $this->assertStringContainsString('Underpaid by 20.00', $r['lines'][0]['note']);
    }

    public function test_payment_from_another_plan_is_flagged(): void
    {
        $r = PaymentValidator::validate($this->rec([['1', 220]], null, 'Organization/OTHER'), ['ClaimResponse/1' => $this->response('1', 220)]);
        $this->assertSame('mismatch', $r['lines'][0]['status']);
        $this->assertStringContainsString('different plan', $r['lines'][0]['note']);
    }

    public function test_rejected_claims_and_preauthorizations_expect_no_payment(): void
    {
        $this->assertNull(PaymentValidator::expected($this->response('1', 0, outcome: 'error')));
        $this->assertNull(PaymentValidator::expected($this->response('1', 100, use: 'preauthorization')));
        $r = PaymentValidator::validate($this->rec([['1', 50]]), ['ClaimResponse/1' => $this->response('1', 0, outcome: 'error')]);
        $this->assertSame('mismatch', $r['status']);
    }

    public function test_declared_total_must_equal_lines(): void
    {
        $r = PaymentValidator::validate($this->rec([['1', 220]], 300), ['ClaimResponse/1' => $this->response('1', 220)]);
        $this->assertSame('mismatch', $r['status']);
        $this->assertStringContainsString('not the sum of its lines', implode(' ', $r['problems']));
    }

    public function test_unknown_claim_response(): void
    {
        $r = PaymentValidator::validate($this->rec([['404', 10]]), []);
        $this->assertSame('unknown', $r['lines'][0]['status']);
        $this->assertSame('mismatch', $r['status']);
    }
}
