{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Support\Fhir;
    use App\Support\FhirForm;
    $editing = $practitioner !== null;
    $name = FhirForm::name($practitioner);
    $npi = $editing ? Fhir::identifier($practitioner, \App\Http\Controllers\DirectoryController::NPI) : null;
    $qual = $editing && isset($practitioner['qualification'][0]) ? Fhir::code($practitioner['qualification'][0]['code'] ?? null) : '';
@endphp
<x-layouts.app :title="$editing ? 'Edit '.Fhir::name($practitioner) : 'New provider'" :subtitle="$editing ? 'Practitioner/'.$practitioner['id'] : 'Adds a FHIR Practitioner'.($portalUser?->isInsurer() ? ' and puts it in your network' : '')">
    <form method="POST" action="{{ $editing ? route('directory.providers.update', $practitioner['id']) : route('directory.providers.store') }}" class="space-y-6">
        @csrf
        @if ($editing) @method('PUT') @endif

        <x-card title="Provider" accent="rose">
            <div class="grid gap-5 md:grid-cols-6">
                <label class="block text-sm md:col-span-1">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Title</span>
                    <input name="prefix" value="{{ old('prefix', $name['prefix']) }}" placeholder="Dr." maxlength="20" class="field">
                </label>
                <label class="block text-sm md:col-span-2">
                    <span class="font-medium text-slate-700 dark:text-slate-200">First and middle names</span>
                    <input name="given" value="{{ old('given', $name['given']) }}" required maxlength="100" class="field">
                </label>
                <label class="block text-sm md:col-span-3">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Last name</span>
                    <input name="family" value="{{ old('family', $name['family']) }}" required maxlength="100" class="field">
                </label>
                <label class="block text-sm md:col-span-3">
                    <span class="font-medium text-slate-700 dark:text-slate-200">NPI <span class="font-normal text-slate-500 dark:text-slate-400">(10 digits)</span></span>
                    <input name="npi" value="{{ old('npi', $npi) }}" inputmode="numeric" pattern="\d{10}" maxlength="10" class="field font-mono">
                </label>
                <label class="block text-sm md:col-span-3">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Qualification</span>
                    <input name="qualification" value="{{ old('qualification', $qual) }}" placeholder="MD, Family medicine" maxlength="60" class="field">
                </label>
            </div>
        </x-card>

        @include('partials.contact-fields', ['resource' => $practitioner, 'accent' => 'rose'])

        <div class="flex gap-3">
            <x-button>{{ $editing ? 'Save provider' : 'Add provider' }}</x-button>
            <x-button variant="secondary" href="{{ $editing ? route('directory.provider', $practitioner['id']) : route('directory.providers') }}">Cancel</x-button>
        </div>
    </form>
</x-layouts.app>
