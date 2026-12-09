{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="Organizations" subtitle="Medical plans (insurers) and healthcare facilities">
    @if ($portalUser?->canManage())
        <x-slot:actions><x-button href="{{ route('directory.organizations.create') }}">New organization</x-button></x-slot:actions>
    @endif
    <x-card accent="indigo">
        <form method="GET" class="flex flex-wrap gap-2">
            <input name="q" value="{{ $q }}" placeholder="Name" class="field max-w-sm !mt-0">
            <select name="type" class="field !mt-0 w-auto">
                <option value="">All types</option>
                <option value="ins" @selected($type === 'ins')>Medical plans</option>
                <option value="prov" @selected($type === 'prov')>Healthcare providers</option>
            </select>
            <x-button class="!mt-0">Search</x-button>
        </form>
    </x-card>
    <x-card accent="indigo" :padding="false">
        @if (empty($organizations))
            <x-empty icon="M3 21h18M5 21V7l7-4 7 4v14M9 21v-4h6v4" color="indigo">No organizations found.</x-empty>
        @else
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">Name</th><th class="px-5 py-2.5">Type</th><th class="px-5 py-2.5">Address</th><th class="px-5 py-2.5">Contact</th>@if ($portalUser?->isInsurer())<th class="px-5 py-2.5">Your network</th>@endif</tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @foreach ($organizations as $o)
                        @php($a = $o['address'][0] ?? null)
                        <tr class="transition duration-150 hover:bg-indigo-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-3"><a class="font-medium text-indigo-700 hover:underline dark:text-indigo-300" href="{{ route('directory.organization', $o['id']) }}">{{ Fhir::name($o) }}</a>@if (($o['active'] ?? true) === false) <x-badge value="cancelled" class="ml-2">Disabled</x-badge>@endif @if ('Organization/'.$o['id'] === $mine)<span class="ml-2 text-xs text-slate-500 dark:text-slate-400">(your company)</span>@endif</td>
                            <td class="px-5 py-3">{{ Fhir::code($o['type'][0] ?? null) }}</td>
                            <td class="px-5 py-3 text-xs text-slate-500 dark:text-slate-400">{{ $a ? implode(', ', array_filter([implode(' ', $a['line'] ?? []), $a['city'] ?? null, $a['state'] ?? null])) : '—' }}</td>
                            <td class="px-5 py-3 text-xs text-slate-500 dark:text-slate-400">{{ collect($o['telecom'] ?? [])->pluck('value')->implode(' · ') ?: '—' }}</td>
                            @if ($portalUser?->isInsurer())<td class="px-5 py-3">@isset($network['Organization/'.$o['id']])<x-badge :value="($network['Organization/'.$o['id']]['active'] ?? true) !== false ? 'active' : 'cancelled'">{{ ($network['Organization/'.$o['id']]['active'] ?? true) !== false ? 'In network' : 'Disabled' }}</x-badge>@else<span class="text-xs text-slate-400">—</span>@endisset</td>@endif
                        </tr>
                    @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
