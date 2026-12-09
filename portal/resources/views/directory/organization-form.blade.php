{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Http\Controllers\DirectoryController;
    use App\Support\Fhir;
    $editing = $organization !== null;
    $npi = $editing ? Fhir::identifier($organization, DirectoryController::NPI) : null;
    $currentType = $editing ? DirectoryController::orgType($organization) : 'prov';
@endphp
<x-layouts.app :title="$editing ? 'Edit '.Fhir::name($organization) : 'New organization'" :subtitle="$editing ? 'Organization/'.$organization['id'] : 'Adds a FHIR Organization'.($portalUser?->isInsurer() ? '; a facility is put in your network' : '')">
    <form method="POST" action="{{ $editing ? route('directory.organizations.update', $organization['id']) : route('directory.organizations.store') }}" class="space-y-6">
        @csrf
        @if ($editing) @method('PUT') @endif

        <x-card title="Organization" accent="indigo">
            <div class="grid gap-5 md:grid-cols-2">
                <label class="block text-sm md:col-span-2">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Name</span>
                    <input name="name" value="{{ old('name', $organization['name'] ?? '') }}" required maxlength="200" class="field">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Type</span>
                    <select name="type" required class="field">
                        @foreach ($types as $code => $label)
                            <option value="{{ $code }}" @selected(old('type', $currentType) === $code)>{{ $label }}</option>
                        @endforeach
                    </select>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">NPI <span class="font-normal text-slate-500 dark:text-slate-400">(10 digits, optional)</span></span>
                    <input name="npi" value="{{ old('npi', $npi) }}" inputmode="numeric" pattern="\d{10}" maxlength="10" class="field font-mono">
                </label>
            </div>
        </x-card>

        @include('partials.contact-fields', ['resource' => $organization, 'accent' => 'indigo'])

        <div class="flex gap-3">
            <x-button>{{ $editing ? 'Save organization' : 'Add organization' }}</x-button>
            <x-button variant="secondary" href="{{ $editing ? route('directory.organization', $organization['id']) : route('directory.organizations') }}">Cancel</x-button>
        </div>
    </form>
</x-layouts.app>
