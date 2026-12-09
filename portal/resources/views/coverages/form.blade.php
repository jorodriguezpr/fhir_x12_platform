{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Http\Controllers\CoverageController;
    use App\Support\Fhir;
    $editing = $coverage !== null;
    $v = CoverageController::values($coverage);
    if (! $editing) {
        $v['payor'] = $defaultPayor;
        $v['start'] = now()->toDateString();
    }
    $planTypes = CoverageController::PLAN_TYPES;
    if ($v['plan_type'] !== '' && ! isset($planTypes[$v['plan_type']])) {
        $planTypes[$v['plan_type']] = Fhir::code($coverage['type'] ?? null);
    }
@endphp
<x-layouts.app :title="$editing ? 'Edit coverage '.($coverage['subscriberId'] ?? '') : 'Add coverage'" :subtitle="'For '.Fhir::name($patient).' · born '.Fhir::date($patient['birthDate'] ?? null)">
    <x-slot:actions>
        <x-button variant="secondary" href="{{ route('patients.show', $patient['id']) }}">Patient</x-button>
    </x-slot:actions>

    <form method="POST" action="{{ $editing ? route('coverages.update', $coverage['id']) : route('coverages.store') }}" class="space-y-6">
        @csrf
        @if ($editing) @method('PUT') @endif
        <input type="hidden" name="patient" value="{{ $patient['id'] }}">

        <x-card title="Policy" accent="sky">
            <div class="grid gap-5 md:grid-cols-2">
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Medical plan (insurer)</span>
                    <select name="payor" required class="field">
                        @foreach ($insurers as $o)
                            <option value="{{ $o['id'] }}" @selected(old('payor', $v['payor']) === $o['id'])>{{ Fhir::name($o) }}</option>
                        @endforeach
                    </select>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Member ID</span>
                    <input name="subscriber_id" value="{{ old('subscriber_id', $v['subscriber_id']) }}" required maxlength="64" class="field font-mono">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Plan type</span>
                    <select name="plan_type" required class="field">
                        @foreach ($planTypes as $code => $label)
                            <option value="{{ $code }}" @selected(old('plan_type', $v['plan_type']) === $code)>{{ $code }} · {{ $label }}</option>
                        @endforeach
                    </select>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Patient's relationship to the subscriber</span>
                    <select name="relationship" required class="field">
                        @foreach (CoverageController::RELATIONSHIPS as $code => $label)
                            <option value="{{ $code }}" @selected(old('relationship', $v['relationship']) === $code)>{{ $label }}</option>
                        @endforeach
                    </select>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Plan name <span class="font-normal text-slate-500 dark:text-slate-400">(optional)</span></span>
                    <input name="plan_name" value="{{ old('plan_name', $v['plan_name']) }}" maxlength="120" class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Group number <span class="font-normal text-slate-500 dark:text-slate-400">(optional)</span></span>
                    <input name="group_number" value="{{ old('group_number', $v['group_number']) }}" maxlength="64" class="field font-mono">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Starts</span>
                    <input type="date" name="start" value="{{ old('start', $v['start']) }}" required class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Ends <span class="font-normal text-slate-500 dark:text-slate-400">(empty = open-ended)</span></span>
                    <input type="date" name="end" value="{{ old('end', $v['end']) }}" class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Network <span class="font-normal text-slate-500 dark:text-slate-400">(optional)</span></span>
                    <input name="network" value="{{ old('network', $v['network']) }}" maxlength="80" class="field">
                </label>
            </div>
        </x-card>

        <x-card title="What the patient pays" accent="amber">
            <div class="grid gap-5 md:grid-cols-2">
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Fixed copay per claim (USD)</span>
                    <input type="number" step="0.01" min="0" name="copay" value="{{ old('copay', $v['copay']) }}" class="field tabular-nums">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Copay percentage of the rest (%)</span>
                    <input type="number" step="0.01" min="0" max="100" name="copay_percent" value="{{ old('copay_percent', $v['copay_percent']) }}" class="field tabular-nums">
                </label>
            </div>
            <p class="mt-3 text-xs text-slate-500 dark:text-slate-400">Claims are adjudicated with these: the fixed copay once per claim, then the percentage of the rest. Other cost lines (deductible, out-of-pocket maximum) are kept as they are.</p>
        </x-card>

        <div class="flex gap-3">
            <x-button>{{ $editing ? 'Save coverage' : 'Add coverage' }}</x-button>
            <x-button variant="secondary" href="{{ route('patients.show', $patient['id']) }}">Cancel</x-button>
        </div>
    </form>

    @if ($manage)
        <x-manage :panel="$manage" accent="sky" what="coverage" />
    @endif
</x-layouts.app>
