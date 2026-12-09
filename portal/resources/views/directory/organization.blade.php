{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Http\Controllers\DirectoryController;
    use App\Support\Fhir;
    use App\Support\FhirForm;
    $o = $organization;
    $addr = FhirForm::address($o);
    $addressText = implode(', ', array_filter([$addr['line'], $addr['city'], $addr['state'], $addr['postalCode']]));
    $type = DirectoryController::orgType($o);
    $enabled = ($o['active'] ?? true) !== false;
@endphp
<x-layouts.app :title="Fhir::name($o)" :subtitle="'Organization/'.$o['id'].' · '.(DirectoryController::ORG_TYPES[$type] ?? Fhir::code($o['type'][0] ?? null))">
    <x-slot:actions>
        <x-button variant="secondary" href="{{ route('directory.organizations') }}">All organizations</x-button>
    </x-slot:actions>

    <div class="grid gap-6 lg:grid-cols-3">
        <x-card title="Organization" accent="indigo">
            <x-slot:actions><x-badge :value="$enabled ? 'active' : 'cancelled'">{{ $enabled ? 'Active' : 'Disabled' }}</x-badge></x-slot:actions>
            <dl class="space-y-2 text-sm">
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Type</dt><dd class="text-right">{{ DirectoryController::ORG_TYPES[$type] ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">NPI</dt><dd class="font-mono text-xs">{{ Fhir::identifier($o, DirectoryController::NPI) ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Phone</dt><dd class="text-right">{{ FhirForm::telecom($o, 'phone') ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Email</dt><dd class="text-right">{{ FhirForm::telecom($o, 'email') ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Address</dt><dd class="text-right">{{ $addressText ?: '—' }}</dd></div>
            </dl>
        </x-card>
        <div class="lg:col-span-2">
            @if ($isInsurer)
                @include('partials.network-box', ['networks' => $networks, 'title' => 'Provider network', 'accent' => 'indigo', 'otherLabel' => 'Provider or facility',
                    'empty' => 'No providers in this network yet. Open a provider or facility and use "Add to my network".', 'provider' => null])
            @elseif ($type === 'prov')
                @include('partials.network-box', ['networks' => $networks, 'title' => 'Insurance networks', 'accent' => 'indigo', 'otherLabel' => 'Insurance company',
                    'empty' => 'Not in any insurance company\'s network yet.', 'provider' => ['type' => 'Organization', 'id' => $o['id']]])
            @endif
        </div>
    </div>

    @if ($manage)
        <x-manage :panel="$manage" accent="indigo" what="organization" :edit="route('directory.organizations.edit', $o['id'])" />
    @endif
</x-layouts.app>
