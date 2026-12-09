{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app :title="Fhir::name($patient)" :subtitle="'Patient/'.$patient['id'].' · born '.Fhir::date($patient['birthDate'] ?? null).' · '.($patient['gender'] ?? '')">
    @if ($portalUser?->isStaff())
        <x-slot:actions>
            <x-button variant="secondary" href="{{ route('eligibility.create', ['patient' => $patient['id']]) }}">Check eligibility</x-button>
            <x-button href="{{ route('claims.create', ['patient' => $patient['id']]) }}">New claim</x-button>
        </x-slot:actions>
    @endif

    {{-- Hero --}}
    @php($firstCoverage = collect($coverages)->first())
    <x-card accent="sky">
        <div class="flex flex-wrap items-center justify-between gap-4">
            <div class="flex flex-wrap items-center gap-2">
                @if (($patient['active'] ?? true) === false)<x-badge value="cancelled">Disabled</x-badge>@endif
                @if ($firstCoverage)
                    @php($inForce = Fhir::coverageInForce($firstCoverage))
                    <x-badge :value="$inForce ? 'in-force' : 'not-in-force'">{{ $inForce ? 'In force' : ucfirst($firstCoverage['status'] ?? 'unknown') }}</x-badge>
                @endif
            </div>
            <div class="flex flex-wrap gap-3 text-sm">
                <span class="rounded-xl bg-sky-50 px-3 py-1.5 dark:bg-sky-500/10">
                    <span class="text-xs text-slate-500 dark:text-slate-400">Coverages</span>
                    <span class="ml-1.5 font-semibold tabular-nums text-sky-800 dark:text-sky-200">{{ count($coverages) }}</span>
                </span>
                <span class="rounded-xl bg-violet-50 px-3 py-1.5 dark:bg-violet-500/10">
                    <span class="text-xs text-slate-500 dark:text-slate-400">Claims</span>
                    <span class="ml-1.5 font-semibold tabular-nums text-violet-800 dark:text-violet-200">{{ count($claims) }}</span>
                </span>
                <span class="rounded-xl bg-emerald-50 px-3 py-1.5 dark:bg-emerald-500/10">
                    <span class="text-xs text-slate-500 dark:text-slate-400">Eligibility checks</span>
                    <span class="ml-1.5 font-semibold tabular-nums text-emerald-800 dark:text-emerald-200">{{ count($eligibility) }}</span>
                </span>
            </div>
        </div>
    </x-card>

    <div class="grid gap-6 lg:grid-cols-3">
        <x-card title="Contact" accent="sky" class="lg:col-span-1">
            <dl class="space-y-2 text-sm">
                @foreach ($patient['telecom'] ?? [] as $t)
                    <div class="flex justify-between gap-4"><dt class="capitalize text-slate-500 dark:text-slate-400">{{ $t['system'] ?? '' }}</dt><dd class="text-right">{{ $t['value'] ?? '' }}</dd></div>
                @endforeach
                @foreach ($patient['address'] ?? [] as $a)
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Address</dt>
                        <dd class="text-right">{{ implode(', ', array_filter([implode(' ', $a['line'] ?? []), $a['city'] ?? null, $a['state'] ?? null, $a['postalCode'] ?? null])) }}</dd></div>
                @endforeach
                @foreach ($patient['identifier'] ?? [] as $i)
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">{{ \App\Http\Controllers\PatientController::IDENTIFIER_LABELS[$i['system'] ?? ''] ?? 'Identifier' }}</dt><dd class="font-mono text-xs">{{ $i['value'] ?? '' }}</dd></div>
                @endforeach
            </dl>
        </x-card>

        <x-card title="Coverage" accent="sky" class="lg:col-span-2" :padding="false">
            @if ($portalUser?->canManage())
                <x-slot:actions><x-button variant="secondary" href="{{ route('coverages.create', ['patient' => $patient['id']]) }}">Add coverage</x-button></x-slot:actions>
            @endif
            @if (empty($coverages))
                <x-empty icon="M9 12l2 2 4-4m6-2a9 9 0 11-18 0 9 9 0 0118 0z" color="sky">No coverage on file.</x-empty>
            @else
                <div class="overflow-x-auto">
                    <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                        <thead class="table-head">
                        <tr><th class="px-5 py-2.5">Plan</th><th class="px-5 py-2.5">Member ID</th><th class="px-5 py-2.5">Period</th><th class="px-5 py-2.5">Relationship</th><th class="px-5 py-2.5">Today</th>@if ($portalUser?->canManage())<th class="px-5 py-2.5"><span class="sr-only">Actions</span></th>@endif</tr>
                        </thead>
                        <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                        @foreach ($coverages as $c)
                            @php($inForce = Fhir::coverageInForce($c))
                            <tr class="transition duration-150 hover:bg-sky-50/50 dark:hover:bg-white/5">
                                <td class="px-5 py-3">
                                    <div class="font-medium">{{ Fhir::name($payors[$c['payor'][0]['reference'] ?? ''] ?? null) }}</div>
                                    <div class="text-xs text-slate-500 dark:text-slate-400">{{ Fhir::code($c['type'] ?? null) }} @isset($c['class'][0]) · {{ $c['class'][0]['name'] ?? $c['class'][0]['value'] }} @endisset</div>
                                </td>
                                <td class="px-5 py-3 font-mono text-xs">{{ $c['subscriberId'] ?? '—' }}</td>
                                <td class="px-5 py-3 text-xs tabular-nums">{{ Fhir::period($c['period'] ?? null) }}</td>
                                <td class="px-5 py-3 text-xs">{{ Fhir::code($c['relationship'] ?? null) }}</td>
                                <td class="px-5 py-3"><x-badge :value="$inForce ? 'in-force' : 'not-in-force'">{{ $inForce ? 'In force' : ($c['status'] === 'active' ? 'Outside period' : ucfirst($c['status'])) }}</x-badge></td>
                                @if ($portalUser?->canManage())<td class="px-5 py-3 text-right"><a class="font-medium text-sky-700 hover:underline dark:text-sky-300" href="{{ route('coverages.edit', $c['id']) }}">Edit</a></td>@endif
                            </tr>
                        @endforeach
                        </tbody>
                    </table>
                </div>
            @endif
        </x-card>
    </div>

    <x-card title="Claims" accent="violet" :padding="false">
        @include('claims._table', ['claims' => $claims, 'included' => ['Patient/'.$patient['id'] => $patient], 'responsesByClaim' => $responsesByClaim])
    </x-card>

    <x-card title="Eligibility checks" accent="emerald" :padding="false">
        @if (empty($eligibility))
            <x-empty icon="M9 12l2 2 4-4m5.6-4.8A11.9 11.9 0 0112 3a11.9 11.9 0 01-8.6 3.2A12 12 0 0012 21a12 12 0 008.6-14.8z" color="emerald">No eligibility checks yet.</x-empty>
        @else
            <ul class="divide-y divide-slate-100 text-sm dark:divide-white/5">
                @foreach ($eligibility as $e)
                    <li class="flex items-center justify-between gap-4 px-5 py-3 transition duration-150 hover:bg-emerald-50/50 dark:hover:bg-white/5">
                        <div class="min-w-0">
                            <div class="{{ $portalUser?->isStaff() ? '' : 'font-medium' }}">
                                @if ($portalUser?->isStaff())<a class="font-medium text-emerald-700 hover:underline dark:text-emerald-300" href="{{ route('eligibility.show', $e['id']) }}">{{ $e['disposition'] ?? 'Eligibility response' }}</a>
                                @else {{ $e['disposition'] ?? 'Eligibility response' }} @endif
                            </div>
                            <div class="text-xs tabular-nums text-slate-500 dark:text-slate-400">{{ Fhir::date($e['created'] ?? null, true) }}</div>
                        </div>
                        @php($anyInForce = collect($e['insurance'] ?? [])->contains(fn ($i) => $i['inforce'] ?? false))
                        <x-badge :value="$anyInForce ? 'in-force' : 'not-in-force'">{{ $anyInForce ? 'Eligible' : 'Not eligible' }}</x-badge>
                    </li>
                @endforeach
            </ul>
        @endif
    </x-card>

    @if ($manage)
        <x-manage :panel="$manage" accent="sky" what="patient" :edit="route('patients.edit', $patient['id'])" />
    @endif
</x-layouts.app>
