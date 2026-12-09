{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="Payment check" :subtitle="Fhir::name($issuer).' · paid '.Fhir::date($rec['paymentDate'] ?? null).(isset($rec['paymentIdentifier']['value']) ? ' · ref '.$rec['paymentIdentifier']['value'] : '')">
    {{-- Hero: match banner --}}
    @php($match = $check['status'] === 'match')
    <div class="relative overflow-hidden rounded-2xl border p-5 shadow-[var(--shadow-soft)]
                {{ $match ? 'border-emerald-200/70 bg-emerald-50 dark:border-emerald-500/20 dark:bg-emerald-500/10' : 'border-rose-200/70 bg-rose-50 dark:border-rose-500/20 dark:bg-rose-500/10' }}">
        <span class="pointer-events-none absolute inset-0 {{ $match ? 'bg-tint-glow [--tint-rgb:16_185_129]' : 'bg-tint-glow [--tint-rgb:244_63_94]' }}" aria-hidden="true"></span>
        <div class="relative">
            <div class="text-lg font-semibold tracking-tight {{ $match ? 'text-emerald-800 dark:text-emerald-200' : 'text-rose-800 dark:text-rose-200' }}">
                {{ $match ? 'The payment matches the adjudicated amounts' : 'The payment does not match' }}
            </div>
            <p class="mt-1 text-sm tabular-nums">Expected {{ number_format($check['expected'], 2) }} USD · paid {{ number_format($check['paid'], 2) }} USD</p>
            @foreach ($check['problems'] as $p)<p class="mt-1 text-sm text-rose-700 dark:text-rose-300">{{ $p }}</p>@endforeach
        </div>
    </div>

    <x-card title="Lines" accent="amber" :padding="false">
        <div class="overflow-x-auto">
            <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                <thead class="table-head">
                <tr><th class="px-5 py-2.5">#</th><th class="px-5 py-2.5">Claim</th><th class="px-5 py-2.5 text-right">Expected</th><th class="px-5 py-2.5 text-right">Paid</th><th class="px-5 py-2.5">Check</th><th class="px-5 py-2.5">Note</th></tr>
                </thead>
                <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                @foreach ($check['lines'] as $l)
                    <tr class="transition duration-150 hover:bg-amber-50/50 dark:hover:bg-white/5">
                        <td class="px-5 py-3 tabular-nums text-slate-500 dark:text-slate-400">{{ $l['index'] }}</td>
                        <td class="px-5 py-3">@if ($l['claim'])<a class="font-medium text-amber-700 hover:underline dark:text-amber-300" href="{{ route('claims.show', Fhir::id($l['claim'])) }}">{{ $l['claim'] }}</a>@else — @endif</td>
                        <td class="px-5 py-3 text-right tabular-nums">{{ $l['expected'] === null ? '—' : number_format($l['expected'], 2) }}</td>
                        <td class="px-5 py-3 text-right font-medium tabular-nums">{{ number_format($l['paid'], 2) }}</td>
                        <td class="px-5 py-3"><x-badge :value="$l['status']">{{ $l['status'] === 'match' ? 'Matches' : ucfirst($l['status']) }}</x-badge></td>
                        <td class="px-5 py-3 text-xs text-slate-500 dark:text-slate-400">{{ $l['note'] }}</td>
                    </tr>
                @endforeach
                </tbody>
            </table>
        </div>
    </x-card>

    @if ($manage)
        <x-manage :panel="$manage" accent="amber" what="payment" />
    @endif
</x-layouts.app>
