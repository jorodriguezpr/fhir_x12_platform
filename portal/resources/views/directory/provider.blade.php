{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Support\Fhir;
    use App\Support\FhirForm;
    $p = $practitioner;
    $addr = FhirForm::address($p);
    $addressText = implode(', ', array_filter([$addr['line'], $addr['city'], $addr['state'], $addr['postalCode']]));
    $quals = collect($p['qualification'] ?? [])->map(fn ($q) => Fhir::code($q['code'] ?? null))->implode(', ');
    $enabled = ($p['active'] ?? true) !== false;
@endphp
<x-layouts.app :title="Fhir::name($p)" :subtitle="'Practitioner/'.$p['id'].($quals ? ' · '.$quals : '')">
    <x-slot:actions>
        <x-button variant="secondary" href="{{ route('directory.providers') }}">All providers</x-button>
    </x-slot:actions>

    <div class="grid gap-6 lg:grid-cols-3">
        <x-card title="Provider" accent="rose">
            <x-slot:actions><x-badge :value="$enabled ? 'active' : 'cancelled'">{{ $enabled ? 'Active' : 'Disabled' }}</x-badge></x-slot:actions>
            <dl class="space-y-2 text-sm">
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">NPI</dt><dd class="font-mono text-xs">{{ Fhir::identifier($p, \App\Http\Controllers\DirectoryController::NPI) ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Qualifications</dt><dd class="text-right">{{ $quals ?: '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Phone</dt><dd class="text-right">{{ FhirForm::telecom($p, 'phone') ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Email</dt><dd class="text-right">{{ FhirForm::telecom($p, 'email') ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Address</dt><dd class="text-right">{{ $addressText ?: '—' }}</dd></div>
            </dl>
        </x-card>
        <div class="lg:col-span-2">
            @include('partials.network-box', ['networks' => $networks, 'title' => 'Insurance networks', 'accent' => 'rose', 'otherLabel' => 'Insurance company',
                'empty' => 'Not in any insurance company\'s network yet.', 'provider' => ['type' => 'Practitioner', 'id' => $p['id']]])
        </div>
    </div>

    @if ($manage)
        <x-manage :panel="$manage" accent="rose" what="provider" :edit="route('directory.providers.edit', $p['id'])" />
    @endif
</x-layouts.app>
