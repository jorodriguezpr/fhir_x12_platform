{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
@php
    $label = Fhir::identifier($claim, 'urn:payerdb:claim') ?? 'Claim/'.$claim['id'];
    $patientRef = $claim['patient']['reference'] ?? '';
    $coverageRef = $claim['insurance'][0]['coverage']['reference'] ?? null;
    $coverage = $coverageRef ? ($linked[$coverageRef] ?? null) : null;
@endphp
<x-layouts.app :title="$label" :subtitle="($claim['use'] === 'claim' ? 'Claim' : ucfirst($claim['use'])).' · '.Fhir::code($claim['type'] ?? null).' · created '.Fhir::date($claim['created'] ?? null)">
    <x-slot:actions>
        @if (isset($linked[$patientRef]))<x-button variant="secondary" href="{{ route('patients.show', Fhir::id($patientRef)) }}">Patient</x-button>@endif
        @if ($manage && $manage['can'] && ($claim['status'] ?? '') !== 'cancelled')<x-button href="{{ route('claims.create', ['correct' => $claim['id']]) }}">Correct claim</x-button>@endif
    </x-slot:actions>

    {{-- Hero: key numbers as stat chips --}}
    @php($resp0 = $responses[0] ?? null)
    <x-card accent="violet">
        <div class="flex flex-wrap items-center justify-between gap-4">
            <div class="flex flex-wrap items-center gap-2">
                @if ($resp0)<x-badge :value="$resp0['outcome']"/>@else<x-badge value="pending">not adjudicated</x-badge>@endif
                <x-badge :value="$claim['status'] ?? null"/>
            </div>
            @if ($resp0)
                <div class="flex flex-wrap gap-3 text-sm">
                    @foreach (['submitted' => 'Billed', 'benefit' => 'Plan pays', 'copay' => 'Patient pays'] as $cat => $lbl)
                        @php($amt = Fhir::total($resp0, $cat))
                        @if ($amt !== null)
                            <span class="rounded-xl bg-violet-50 px-3 py-1.5 dark:bg-violet-500/10">
                                <span class="text-xs text-slate-500 dark:text-slate-400">{{ $lbl }}</span>
                                <span class="ml-1.5 font-semibold tabular-nums text-violet-800 dark:text-violet-200">{{ number_format($amt, 2) }}</span>
                            </span>
                        @endif
                    @endforeach
                </div>
            @else
                <span class="rounded-xl bg-slate-100 px-3 py-1.5 text-sm dark:bg-white/5"><span class="text-xs text-slate-500 dark:text-slate-400">Billed</span>
                    <span class="ml-1.5 font-semibold tabular-nums">{{ Fhir::money($claim['total'] ?? null) }}</span></span>
            @endif
        </div>
    </x-card>

    <div class="grid gap-6 lg:grid-cols-3">
        <x-card title="Parties" accent="violet">
            <dl class="space-y-2 text-sm">
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Patient</dt><dd class="text-right">{{ Fhir::name($linked[$patientRef] ?? null) }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Provider</dt><dd class="text-right">{{ Fhir::name($linked[$claim['provider']['reference'] ?? ''] ?? null) }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Plan</dt><dd class="text-right">{{ Fhir::name($linked[$claim['insurer']['reference'] ?? ''] ?? null) }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Coverage</dt>
                    <dd class="text-right">{{ $coverage ? ($coverage['subscriberId'] ?? $coverageRef) : ($claim['insurance'][0]['coverage']['display'] ?? '—') }}
                        @if ($coverage)<div class="text-xs tabular-nums text-slate-500 dark:text-slate-400">{{ Fhir::period($coverage['period'] ?? null) }}</div>@endif</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Priority</dt><dd>{{ Fhir::code($claim['priority'] ?? null) }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Billable period</dt><dd class="tabular-nums">{{ Fhir::period($claim['billablePeriod'] ?? null) }}</dd></div>
                @foreach ($claim['diagnosis'] ?? [] as $d)
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Diagnosis {{ $d['sequence'] }}</dt><dd>{{ Fhir::code($d['diagnosisCodeableConcept'] ?? null) }}</dd></div>
                @endforeach
            </dl>
        </x-card>

        <x-card title="Services billed" accent="violet" class="lg:col-span-2" :padding="false">
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">#</th><th class="px-5 py-2.5">Service</th><th class="px-5 py-2.5 text-right">Qty</th><th class="px-5 py-2.5 text-right">Unit price</th><th class="px-5 py-2.5 text-right">Net</th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @forelse ($claim['item'] ?? [] as $item)
                        <tr class="transition duration-150 hover:bg-violet-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-2.5 tabular-nums text-slate-500 dark:text-slate-400">{{ $item['sequence'] }}</td>
                            <td class="px-5 py-2.5">{{ $item['productOrService']['coding'][0]['code'] ?? '' }} <span class="text-slate-500 dark:text-slate-400">{{ $item['productOrService']['text'] ?? ($item['productOrService']['coding'][0]['display'] ?? '') }}</span></td>
                            <td class="px-5 py-2.5 text-right tabular-nums">{{ $item['quantity']['value'] ?? 1 }}</td>
                            <td class="px-5 py-2.5 text-right tabular-nums">{{ Fhir::money($item['unitPrice'] ?? null) }}</td>
                            <td class="px-5 py-2.5 text-right tabular-nums">{{ Fhir::money($item['net'] ?? null) }}</td>
                        </tr>
                    @empty
                        <tr><td colspan="5"><x-empty>No service lines.</x-empty></td></tr>
                    @endforelse
                    </tbody>
                    <tfoot><tr class="bg-slate-50/60 font-medium dark:bg-white/5"><td colspan="4" class="px-5 py-2.5 text-right">Total billed</td><td class="px-5 py-2.5 text-right tabular-nums">{{ Fhir::money($claim['total'] ?? null) }}</td></tr></tfoot>
                </table>
            </div>
        </x-card>
    </div>

    @forelse ($responses as $r)
        <x-card accent="violet" :title="'Adjudication · '.Fhir::date($r['created'] ?? null, true)">
            <x-slot:actions><x-badge :value="$r['outcome']" /></x-slot:actions>
            <p class="text-sm text-slate-700 dark:text-slate-200">{{ $r['disposition'] ?? '' }}</p>
            @foreach ($r['error'] ?? [] as $err)<p class="mt-1 text-sm text-rose-700 dark:text-rose-300">{{ Fhir::code($err['code'] ?? null) }}</p>@endforeach
            @if ($r['preAuthRef'] ?? null)<p class="mt-2 text-sm">Pre-authorization reference: <span class="font-mono">{{ $r['preAuthRef'] }}</span></p>@endif

            <div class="mt-4 grid gap-4 sm:grid-cols-4">
                @foreach (['submitted' => 'Submitted', 'copay' => 'Patient pays', 'deductible' => 'Deductible', 'benefit' => 'Plan pays'] as $cat => $catLabel)
                    @php($amount = Fhir::total($r, $cat))
                    @if ($amount !== null)
                        <div class="rounded-xl bg-slate-50/80 p-3 dark:bg-white/5"><div class="text-xs text-slate-500 dark:text-slate-400">{{ $catLabel }}</div><div class="text-lg font-semibold tabular-nums">{{ number_format($amount, 2) }}</div></div>
                    @endif
                @endforeach
            </div>

            {{-- Benefit vs patient share as a simple horizontal bar --}}
            @php($benefit = Fhir::total($r, 'benefit'))
            @php($copay = Fhir::total($r, 'copay'))
            @php($both = ($benefit ?? 0) + ($copay ?? 0))
            @if ($both > 0)
                <div class="mt-4">
                    <div class="flex h-3 w-full overflow-hidden rounded-full bg-slate-100 dark:bg-white/10">
                        <div class="bg-linear-to-r from-brand-500 to-accent-500" style="width: {{ ($benefit ?? 0) / $both * 100 }}%"></div>
                        <div class="bg-amber-400" style="width: {{ ($copay ?? 0) / $both * 100 }}%"></div>
                    </div>
                    <div class="mt-1.5 flex gap-4 text-xs text-slate-500 dark:text-slate-400">
                        <span class="inline-flex items-center gap-1.5"><span class="h-2 w-2 rounded-full bg-brand-500"></span>Plan pays {{ number_format($benefit ?? 0, 2) }}</span>
                        <span class="inline-flex items-center gap-1.5"><span class="h-2 w-2 rounded-full bg-amber-400"></span>Patient pays {{ number_format($copay ?? 0, 2) }}</span>
                    </div>
                </div>
            @endif

            @if (isset($r['payment']))
                <p class="mt-4 text-sm">Payment: <span class="font-medium tabular-nums">{{ Fhir::money($r['payment']['amount'] ?? null) }}</span>
                    ({{ Fhir::code($r['payment']['type'] ?? null) }}{{ isset($r['payment']['date']) ? ', '.Fhir::date($r['payment']['date']) : '' }})</p>
            @endif
            @if (! empty($r['item']))
                <table class="mt-4 min-w-full text-sm">
                    <thead class="text-left text-xs text-slate-500 dark:text-slate-400"><tr><th class="py-1">Line</th><th class="py-1">Adjudication</th></tr></thead>
                    <tbody>
                    @foreach ($r['item'] as $ri)
                        <tr class="border-t border-slate-100 dark:border-white/10"><td class="py-2 pr-4 tabular-nums text-slate-500 dark:text-slate-400">{{ $ri['itemSequence'] }}</td>
                            <td class="py-2">@foreach ($ri['adjudication'] ?? [] as $a)<span class="mr-3 whitespace-nowrap tabular-nums">{{ Fhir::code($a['category'] ?? null) }}: {{ isset($a['amount']) ? Fhir::money($a['amount']) : ($a['value'] ?? '') }}</span>@endforeach</td></tr>
                    @endforeach
                    </tbody>
                </table>
            @endif
        </x-card>
    @empty
        <x-card accent="violet"><x-empty color="violet" icon="M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2">This claim has not been adjudicated yet.</x-empty></x-card>
    @endforelse

    @if ($manage)
        <x-manage :panel="$manage" accent="violet" what="claim" />
    @endif
</x-layouts.app>
