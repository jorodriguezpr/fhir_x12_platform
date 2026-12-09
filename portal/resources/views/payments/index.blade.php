{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="Payments" subtitle="Payments received from medical plans (PaymentReconciliation), checked against what each plan said it would pay">
    <x-slot:actions><x-button href="{{ route('payments.create') }}">Record a payment</x-button></x-slot:actions>

    <x-card title="Payments received" accent="amber" :padding="false">
        @if (empty($reconciliations))
            <x-empty icon="M17 9V7a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2m2 4h10a2 2 0 002-2v-6a2 2 0 00-2-2H9a2 2 0 00-2 2v6a2 2 0 002 2zm7-5a2 2 0 11-4 0 2 2 0 014 0z" color="amber">No payments recorded yet.</x-empty>
        @else
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">Payment date</th><th class="px-5 py-2.5">Plan</th><th class="px-5 py-2.5">Reference</th><th class="px-5 py-2.5 text-right">Expected</th><th class="px-5 py-2.5 text-right">Paid</th><th class="px-5 py-2.5">Check</th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @foreach ($reconciliations as ['resource' => $rec, 'check' => $check])
                        <tr class="transition duration-150 hover:bg-amber-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-3 tabular-nums"><a class="font-medium text-amber-700 hover:underline dark:text-amber-300" href="{{ route('payments.show', $rec['id']) }}">{{ Fhir::date($rec['paymentDate'] ?? null) }}</a></td>
                            <td class="px-5 py-3">{{ Fhir::name($included[$rec['paymentIssuer']['reference'] ?? ''] ?? null) }}</td>
                            <td class="px-5 py-3 font-mono text-xs">{{ $rec['paymentIdentifier']['value'] ?? '—' }}</td>
                            <td class="px-5 py-3 text-right tabular-nums">{{ number_format($check['expected'], 2) }}</td>
                            <td class="px-5 py-3 text-right font-medium tabular-nums">{{ number_format($check['paid'], 2) }}</td>
                            <td class="px-5 py-3"><x-badge :value="$check['status']">{{ $check['status'] === 'match' ? 'Matches' : count($check['problems']).' problem(s)' }}</x-badge></td>
                        </tr>
                    @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>

    <x-card title="Waiting for payment" accent="amber" :padding="false">
        @if (empty($outstanding))
            <x-empty icon="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z" color="amber">Every claim the plans agreed to pay has a payment recorded.</x-empty>
        @else
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">Claim</th><th class="px-5 py-2.5">Adjudicated</th><th class="px-5 py-2.5 text-right">Plan agreed to pay</th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @foreach ($outstanding as $o)
                        <tr class="transition duration-150 hover:bg-amber-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-3"><a class="font-medium text-amber-700 hover:underline dark:text-amber-300" href="{{ route('claims.show', Fhir::id($o['response']['request']['reference'] ?? '')) }}">{{ $o['response']['request']['reference'] ?? '' }}</a></td>
                            <td class="px-5 py-3 tabular-nums text-slate-500 dark:text-slate-400">{{ Fhir::date($o['response']['created'] ?? null) }}</td>
                            <td class="px-5 py-3 text-right font-medium tabular-nums">{{ number_format($o['expected'], 2) }}</td>
                        </tr>
                    @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
