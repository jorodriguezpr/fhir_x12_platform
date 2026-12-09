{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
@php($eligible = collect($response['insurance'] ?? [])->contains(fn ($i) => $i['inforce'] ?? false))
<x-layouts.app title="Eligibility result" :subtitle="Fhir::name($patient).' · '.Fhir::name($insurer).' · '.Fhir::date($response['created'] ?? null, true)">
    <x-slot:actions>
        <x-button variant="secondary" href="{{ route('patients.show', $patient['id']) }}">Patient</x-button>
        @if ($eligible)<x-button href="{{ route('claims.create', ['patient' => $patient['id']]) }}">New claim</x-button>@endif
    </x-slot:actions>

    {{-- Hero: result banner --}}
    <div class="relative overflow-hidden rounded-2xl border p-5 shadow-[var(--shadow-soft)]
                {{ $eligible ? 'border-emerald-200/70 bg-emerald-50 dark:border-emerald-500/20 dark:bg-emerald-500/10' : 'border-rose-200/70 bg-rose-50 dark:border-rose-500/20 dark:bg-rose-500/10' }}">
        <span class="pointer-events-none absolute inset-0 {{ $eligible ? 'bg-tint-glow [--tint-rgb:16_185_129]' : 'bg-tint-glow [--tint-rgb:244_63_94]' }}" aria-hidden="true"></span>
        <div class="relative flex flex-wrap items-center justify-between gap-4">
            <div>
                <div class="text-lg font-semibold tracking-tight {{ $eligible ? 'text-emerald-800 dark:text-emerald-200' : 'text-rose-800 dark:text-rose-200' }}">{{ $eligible ? 'Eligible' : 'Not eligible' }}</div>
                <p class="mt-1 text-sm {{ $eligible ? 'text-emerald-700 dark:text-emerald-300' : 'text-rose-700 dark:text-rose-300' }}">{{ $response['disposition'] ?? '' }}</p>
                @foreach ($response['error'] ?? [] as $err)
                    <p class="mt-1 text-xs text-rose-700 dark:text-rose-300">{{ Fhir::code($err['code'] ?? null) }}</p>
                @endforeach
            </div>
            <x-badge :value="$eligible ? 'in-force' : 'not-in-force'">{{ $eligible ? 'Eligible' : 'Not eligible' }}</x-badge>
        </div>
    </div>

    @foreach ($response['insurance'] ?? [] as $ins)
        @php($cov = $coverages[$ins['coverage']['reference'] ?? ''] ?? null)
        <x-card :title="($cov['subscriberId'] ?? $ins['coverage']['reference']).' · '.Fhir::code($cov['type'] ?? null)" accent="emerald">
            <x-slot:actions><x-badge :value="($ins['inforce'] ?? false) ? 'in-force' : 'not-in-force'">{{ ($ins['inforce'] ?? false) ? 'In force' : 'Not in force' }}</x-badge></x-slot:actions>
            <dl class="grid gap-3 text-sm md:grid-cols-3">
                <div><dt class="text-slate-500 dark:text-slate-400">Benefit period</dt><dd class="tabular-nums">{{ Fhir::period($ins['benefitPeriod'] ?? null) }}</dd></div>
                <div><dt class="text-slate-500 dark:text-slate-400">Coverage status</dt><dd class="capitalize">{{ $cov['status'] ?? '—' }}</dd></div>
                <div><dt class="text-slate-500 dark:text-slate-400">Plan</dt><dd>{{ $cov['class'][0]['name'] ?? $cov['class'][0]['value'] ?? '—' }}</dd></div>
            </dl>
            @foreach ($ins['item'] ?? [] as $item)
                <div class="mt-4 rounded-xl border border-slate-100 dark:border-white/10">
                    <div class="rounded-t-xl border-b border-slate-100 bg-slate-50/60 px-4 py-2 text-xs font-medium text-slate-600 dark:border-white/10 dark:bg-white/5 dark:text-slate-300">
                        {{ Fhir::code($item['category'] ?? $item['productOrService'] ?? null) }}
                        @if ($item['description'] ?? null) · {{ $item['description'] }} @endif
                        @if ($item['authorizationRequired'] ?? false) · <span class="text-amber-700 dark:text-amber-300">authorization required</span>@endif
                    </div>
                    @if (empty($item['benefit']))
                        <p class="px-4 py-2 text-xs text-slate-500 dark:text-slate-400">No cost-sharing details on file for this plan.</p>
                    @else
                        <table class="min-w-full text-sm">
                            @foreach ($item['benefit'] as $b)
                                <tr class="border-t border-slate-50 transition duration-150 hover:bg-emerald-50/40 dark:border-white/5 dark:hover:bg-white/5">
                                    <td class="px-4 py-2 text-slate-600 dark:text-slate-300">{{ Fhir::code($b['type'] ?? null) }}</td>
                                    <td class="px-4 py-2 text-right tabular-nums">
                                        @isset($b['allowedMoney']) {{ Fhir::money($b['allowedMoney']) }} @endisset
                                        @isset($b['allowedUnsignedInt']) {{ $b['allowedUnsignedInt'] }} % @endisset
                                    </td>
                                    <td class="px-4 py-2 text-right text-xs tabular-nums text-slate-500 dark:text-slate-400">@isset($b['usedMoney']) used {{ Fhir::money($b['usedMoney']) }} @endisset</td>
                                </tr>
                            @endforeach
                        </table>
                    @endif
                </div>
            @endforeach
        </x-card>
    @endforeach

    @if ($manage)
        <x-manage :panel="$manage" accent="emerald" what="eligibility check" />
    @endif
</x-layouts.app>
