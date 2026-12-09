{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; use App\Support\PaymentValidator; @endphp
<x-layouts.app title="Record a payment" subtitle="Enter what the plan paid for each claim; it is checked against the plan's own adjudication">
    <x-card title="1. Which plan paid?" accent="amber">
        <form method="GET" class="flex flex-wrap items-end gap-3">
            <label class="block">
                <span class="text-xs font-medium text-slate-600 dark:text-slate-400">Plan</span>
                <select name="insurer" class="field !mt-0 w-auto">
                    @foreach ($insurers as $o)<option value="{{ $o['id'] }}" @selected($issuer === $o['id'])>{{ Fhir::name($o) }}</option>@endforeach
                </select>
            </label>
            <x-button variant="secondary">Show its claims</x-button>
        </form>
    </x-card>

    @if ($issuer)
        <form method="POST" action="{{ route('payments.store') }}" class="space-y-6">
            @csrf
            <input type="hidden" name="insurer" value="{{ $issuer }}">
            <x-card title="2. Payment" accent="amber">
                <div class="grid gap-5 md:grid-cols-2">
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Payment date</span>
                        <input type="date" name="payment_date" value="{{ old('payment_date', now()->toDateString()) }}" required class="field"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Check / EFT number</span>
                        <input name="payment_identifier" value="{{ old('payment_identifier') }}" class="field"></label>
                </div>
            </x-card>
            <x-card title="3. Amount paid per claim" accent="amber" :padding="false">
                @if (empty($responses))
                    <x-empty icon="M17 9V7a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2m2 4h10a2 2 0 002-2v-6a2 2 0 00-2-2H9a2 2 0 00-2 2v6a2 2 0 002 2zm7-5a2 2 0 11-4 0 2 2 0 014 0z" color="amber">This plan has no adjudicated claims to pay.</x-empty>
                @else
                    <div class="overflow-x-auto">
                        <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                            <thead class="table-head">
                            <tr><th class="px-5 py-2.5">Claim</th><th class="px-5 py-2.5">Adjudicated</th><th class="px-5 py-2.5 text-right">Plan agreed to pay</th><th class="px-5 py-2.5">Amount received</th></tr>
                            </thead>
                            <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                            @foreach (array_values($responses) as $i => $r)
                                <tr class="transition duration-150 hover:bg-amber-50/50 dark:hover:bg-white/5">
                                    <td class="px-5 py-3 font-mono text-xs">{{ $r['request']['reference'] ?? '' }}<input type="hidden" name="lines[{{ $i }}][response]" value="{{ $r['id'] }}"></td>
                                    <td class="px-5 py-3 tabular-nums text-slate-500 dark:text-slate-400">{{ Fhir::date($r['created'] ?? null) }}</td>
                                    <td class="px-5 py-3 text-right tabular-nums">{{ number_format(PaymentValidator::expected($r) ?? 0, 2) }}</td>
                                    <td class="px-5 py-3"><input type="number" step="0.01" min="0" name="lines[{{ $i }}][amount]" value="{{ old("lines.$i.amount") }}" class="w-36 rounded-xl border border-slate-300/80 bg-white px-2 py-1.5 text-sm shadow-sm transition focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-500/30 dark:border-white/10 dark:bg-slate-900 dark:text-slate-100 dark:focus:ring-brand-500/40"></td>
                                </tr>
                            @endforeach
                            </tbody>
                        </table>
                    </div>
                @endif
            </x-card>
            <x-button>Record payment</x-button>
        </form>
    @endif
</x-layouts.app>
