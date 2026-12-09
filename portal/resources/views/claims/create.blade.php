{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="New claim" subtitle="Submits a Claim to the plan for adjudication (Claim/$submit)">
    @if (! $patient)
        <x-card title="1. Choose the patient" accent="violet">
            <form method="GET" action="{{ route('patients.index') }}" class="flex gap-2">
                <input name="q" placeholder="Name or member ID" class="field max-w-md !mt-0">
                <x-button class="!mt-0">Find patient</x-button>
            </form>
            <p class="mt-3 text-xs text-slate-500 dark:text-slate-400">Then use “New claim” on the patient's row.</p>
        </x-card>
    @elseif (empty($coverages))
        <x-card accent="violet">
            <p class="text-sm text-slate-700 dark:text-slate-200">{{ Fhir::name($patient) }} has no active coverage on file, so there is no plan to bill.</p>
            <div class="mt-4"><x-button variant="secondary" href="{{ route('eligibility.create', ['patient' => $patient['id']]) }}">Check eligibility</x-button></div>
        </x-card>
    @else
        <form method="POST" action="{{ route('claims.store') }}" class="space-y-6">
            @csrf
            <input type="hidden" name="patient" value="{{ $patient['id'] }}">
            @if ($correcting)
                <input type="hidden" name="correct" value="{{ $correcting['id'] }}">
                <x-card accent="amber">
                    <p class="text-sm text-slate-700 dark:text-slate-200">Correcting claim <a class="font-medium text-violet-700 hover:underline dark:text-violet-300" href="{{ route('claims.show', $correcting['id']) }}">{{ Fhir::identifier($correcting, 'urn:payerdb:claim') ?? 'Claim/'.$correcting['id'] }}</a>.
                        The corrected claim is submitted and adjudicated as a new claim that refers to the original, and the original is cancelled.</p>
                </x-card>
            @endif
            <x-card :title="'Patient & coverage'" accent="violet">
                <div class="grid gap-5 md:grid-cols-3">
                    <label class="block text-sm md:col-span-2">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Coverage to bill</span>
                        <select name="coverage" required class="field">
                            @foreach ($coverages as $c)
                                <option value="{{ $c['id'] }}" @selected(old('coverage') === $c['id'])>{{ $c['subscriberId'] ?? 'Coverage/'.$c['id'] }} · {{ Fhir::code($c['type'] ?? null) }} · {{ Fhir::period($c['period'] ?? null) }}{{ Fhir::coverageInForce($c) ? '' : ' (outside period today)' }}</option>
                            @endforeach
                        </select>
                        <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">Patient: {{ Fhir::name($patient) }}</span>
                    </label>
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Provider</span>
                        <select name="provider" required class="field">
                            @foreach ($practitioners as $p)<option value="{{ $p['id'] }}" @selected(old('provider') === $p['id'])>{{ Fhir::name($p) }}</option>@endforeach
                        </select>
                    </label>
                </div>
            </x-card>

            <x-card title="Service" accent="violet">
                <div class="grid gap-5 md:grid-cols-3">
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Kind</span>
                        <select name="use" class="field">
                            <option value="claim">Claim (bill for services given)</option>
                            <option value="preauthorization" @selected(old('use') === 'preauthorization')>Pre-authorization</option>
                            <option value="predetermination" @selected(old('use') === 'predetermination')>Predetermination (estimate)</option>
                        </select>
                    </label>
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Type</span>
                        <select name="type" class="field">
                            @foreach (['professional', 'institutional', 'oral', 'pharmacy', 'vision'] as $t)<option @selected(old('type', 'professional') === $t)>{{ $t }}</option>@endforeach
                        </select>
                    </label>
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Priority</span>
                        <select name="priority" class="field">
                            <option value="normal">normal</option><option value="stat" @selected(old('priority') === 'stat')>stat (urgent)</option><option value="deferred" @selected(old('priority') === 'deferred')>deferred</option>
                        </select>
                    </label>
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Date of service</span>
                        <input type="date" name="service_date" value="{{ old('service_date', now()->toDateString()) }}" required class="field">
                    </label>
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Diagnosis (ICD-10-CM)</span>
                        <input name="diagnosis" value="{{ old('diagnosis') }}" placeholder="e.g. J06.9" class="field">
                    </label>
                </div>
            </x-card>

            <x-card title="Items" accent="violet">
                <div class="space-y-3">
                    <div class="grid grid-cols-12 gap-3 text-xs font-medium uppercase tracking-wide text-slate-500 dark:text-slate-400">
                        <div class="col-span-3">Code (CPT/HCPCS)</div><div class="col-span-5">Description</div><div class="col-span-2">Qty</div><div class="col-span-2">Unit price (USD)</div>
                    </div>
                    @for ($i = 0; $i < 5; $i++)
                        <div class="grid grid-cols-12 gap-3">
                            <div class="col-span-3"><input name="items[{{ $i }}][code]" value="{{ old("items.$i.code") }}" class="field !mt-0"></div>
                            <div class="col-span-5"><input name="items[{{ $i }}][description]" value="{{ old("items.$i.description") }}" class="field !mt-0"></div>
                            <div class="col-span-2"><input type="number" min="1" step="1" name="items[{{ $i }}][quantity]" value="{{ old("items.$i.quantity", 1) }}" class="field !mt-0"></div>
                            <div class="col-span-2"><input type="number" min="0" step="0.01" name="items[{{ $i }}][unit_price]" value="{{ old("items.$i.unit_price") }}" class="field !mt-0"></div>
                        </div>
                    @endfor
                </div>
                <p class="mt-3 text-xs text-slate-500 dark:text-slate-400">Empty lines are ignored.</p>
            </x-card>
            <x-button>Submit claim</x-button>
        </form>
    @endif
</x-layouts.app>
