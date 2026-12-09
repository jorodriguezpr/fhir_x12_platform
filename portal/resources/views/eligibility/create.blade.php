{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="Check eligibility" subtitle="Sends a CoverageEligibilityRequest to the plan ($submit)">
    @if (! $patient)
        <x-card title="1. Choose the patient" accent="emerald">
            <form method="GET" action="{{ route('patients.index') }}" class="flex gap-2">
                <input name="q" placeholder="Name, member ID, record or contract number" class="field max-w-md !mt-0">
                <x-button class="!mt-0">Find patient</x-button>
            </form>
            <p class="mt-3 text-xs text-slate-500 dark:text-slate-400">Then use “Eligibility” on the patient's row.</p>
        </x-card>
    @else
        <form method="POST" action="{{ route('eligibility.store') }}" class="space-y-6">
            @csrf
            <input type="hidden" name="patient" value="{{ $patient['id'] }}">
            <x-card title="Patient" accent="emerald">
                <div class="text-sm"><span class="font-medium">{{ Fhir::name($patient) }}</span> · born <span class="tabular-nums">{{ Fhir::date($patient['birthDate'] ?? null) }}</span></div>
            </x-card>

            <x-card title="Request" accent="emerald">
                <div class="grid gap-5 md:grid-cols-2">
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Medical plan (insurer)</span>
                        <select name="insurer" required class="field">
                            @foreach ($insurers as $o)
                                <option value="{{ $o['id'] }}" @selected(old('insurer') === $o['id'])>{{ Fhir::name($o) }}</option>
                            @endforeach
                        </select>
                    </label>
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Date of service</span>
                        <input type="date" name="service_date" value="{{ old('service_date', now()->toDateString()) }}" required class="field">
                    </label>
                    <label class="block text-sm md:col-span-2">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Coverage to check</span>
                        <select name="coverage" class="field">
                            <option value="">Any coverage of this patient with the chosen plan</option>
                            @foreach ($coverages as $c)
                                <option value="{{ $c['id'] }}">{{ $c['subscriberId'] ?? 'Coverage/'.$c['id'] }} · {{ Fhir::code($c['type'] ?? null) }} · {{ Fhir::period($c['period'] ?? null) }} · {{ $c['status'] }}</option>
                            @endforeach
                        </select>
                    </label>
                    <fieldset class="text-sm md:col-span-2">
                        <span class="font-medium text-slate-700 dark:text-slate-200">Purpose</span>
                        <div class="mt-2 flex flex-wrap gap-4">
                            @foreach (['validation' => 'Is the coverage in force?', 'benefits' => 'Benefits and patient costs', 'auth-requirements' => 'Is authorization required?', 'discovery' => 'Find other coverage'] as $code => $label)
                                <label class="inline-flex items-center gap-2"><input type="checkbox" name="purpose[]" value="{{ $code }}" @checked(in_array($code, old('purpose', ['validation', 'benefits']), true)) class="size-4 rounded border-slate-300 text-brand-600 focus:ring-brand-500/40 dark:border-white/20 dark:bg-slate-900"> {{ $label }}</label>
                            @endforeach
                        </div>
                    </fieldset>
                </div>
            </x-card>
            <x-button>Check eligibility</x-button>
        </form>
    @endif
</x-layouts.app>
