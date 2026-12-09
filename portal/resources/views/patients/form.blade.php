{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Support\Fhir;
    use App\Support\FhirForm;
    $editing = $patient !== null;
    $name = FhirForm::name($patient);
    $addr = FhirForm::address($patient);
    $recordNumber = $editing ? Fhir::identifier($patient, \App\Http\Controllers\PatientController::RECORD_NUMBER) : null;
    $contractNumber = $editing ? Fhir::identifier($patient, \App\Http\Controllers\PatientController::CONTRACT_NUMBER) : null;
@endphp
<x-layouts.app :title="$editing ? 'Edit '.Fhir::name($patient) : 'New patient'" :subtitle="$editing ? 'Patient/'.$patient['id'] : 'Adds a FHIR Patient'">
    <form method="POST" action="{{ $editing ? route('patients.update', $patient['id']) : route('patients.store') }}" class="space-y-6">
        @csrf
        @if ($editing) @method('PUT') @endif

        <x-card title="Person" accent="sky">
            <div class="grid gap-5 md:grid-cols-2">
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">First and middle names</span>
                    <input name="given" value="{{ old('given', $name['given']) }}" required maxlength="100" class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Last name</span>
                    <input name="family" value="{{ old('family', $name['family']) }}" required maxlength="100" class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Date of birth</span>
                    <input type="date" name="birth_date" value="{{ old('birth_date', $patient['birthDate'] ?? '') }}" required class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Gender</span>
                    <select name="gender" required class="field">
                        @foreach (['female' => 'Female', 'male' => 'Male', 'other' => 'Other', 'unknown' => 'Unknown'] as $code => $label)
                            <option value="{{ $code }}" @selected(old('gender', $patient['gender'] ?? '') === $code)>{{ $label }}</option>
                        @endforeach
                    </select>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Record number <span class="font-normal text-slate-500 dark:text-slate-400">(optional)</span></span>
                    <input name="record_number" value="{{ old('record_number', $recordNumber) }}" maxlength="64" class="field font-mono">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Contract number <span class="font-normal text-slate-500 dark:text-slate-400">(optional)</span></span>
                    <input name="contract_number" value="{{ old('contract_number', $contractNumber) }}" maxlength="64" class="field font-mono">
                </label>
            </div>
        </x-card>

        @include('partials.contact-fields', ['resource' => $patient, 'accent' => 'sky'])

        <div class="flex gap-3">
            <x-button>{{ $editing ? 'Save patient' : 'Add patient' }}</x-button>
            <x-button variant="secondary" href="{{ $editing ? route('patients.show', $patient['id']) : route('patients.index') }}">Cancel</x-button>
        </div>
    </form>
</x-layouts.app>
