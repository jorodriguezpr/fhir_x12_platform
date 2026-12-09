{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="Providers" subtitle="Practitioners on the platform">
    @if ($portalUser?->canManage())
        <x-slot:actions><x-button href="{{ route('directory.providers.create') }}">New provider</x-button></x-slot:actions>
    @endif
    <x-card accent="rose">
        <form method="GET" class="flex gap-2">
            <input name="q" value="{{ $q }}" placeholder="Name or 10-digit NPI" class="field max-w-md !mt-0">
            <x-button class="!mt-0">Search</x-button>
        </form>
    </x-card>
    <x-card accent="rose" :padding="false">
        @if (empty($practitioners))
            <x-empty icon="M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5" color="rose">No providers found.</x-empty>
        @else
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">Name</th><th class="px-5 py-2.5">NPI</th><th class="px-5 py-2.5">Qualifications</th><th class="px-5 py-2.5">Contact</th><th class="px-5 py-2.5">Status</th>@if ($portalUser?->isInsurer())<th class="px-5 py-2.5">Your network</th>@endif</tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @foreach ($practitioners as $p)
                        <tr class="transition duration-150 hover:bg-rose-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-3"><a class="font-medium text-rose-700 hover:underline dark:text-rose-300" href="{{ route('directory.provider', $p['id']) }}">{{ Fhir::name($p) }}</a></td>
                            <td class="px-5 py-3 font-mono text-xs">{{ Fhir::identifier($p, 'http://hl7.org/fhir/sid/us-npi') ?? '—' }}</td>
                            <td class="px-5 py-3 text-xs">{{ collect($p['qualification'] ?? [])->map(fn ($q) => Fhir::code($q['code'] ?? null))->implode(', ') ?: '—' }}</td>
                            <td class="px-5 py-3 text-xs text-slate-500 dark:text-slate-400">{{ collect($p['telecom'] ?? [])->pluck('value')->implode(' · ') ?: '—' }}</td>
                            <td class="px-5 py-3"><x-badge :value="($p['active'] ?? true) ? 'active' : 'cancelled'">{{ ($p['active'] ?? true) ? 'Active' : 'Inactive' }}</x-badge></td>
                            @if ($portalUser?->isInsurer())<td class="px-5 py-3">@isset($network['Practitioner/'.$p['id']])<x-badge :value="($network['Practitioner/'.$p['id']]['active'] ?? true) !== false ? 'active' : 'cancelled'">{{ ($network['Practitioner/'.$p['id']]['active'] ?? true) !== false ? 'In network' : 'Disabled' }}</x-badge>@else<span class="text-xs text-slate-400">—</span>@endisset</td>@endif
                        </tr>
                    @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
