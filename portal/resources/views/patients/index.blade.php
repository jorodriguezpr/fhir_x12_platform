{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
<x-layouts.app title="Patients" subtitle="Search by name or by a member / record number">
    @if ($portalUser?->canManage())
        <x-slot:actions><x-button href="{{ route('patients.create') }}">New patient</x-button></x-slot:actions>
    @endif
    <x-card accent="sky">
        <form method="GET" class="flex gap-2">
            <input name="q" value="{{ $q }}" placeholder="Name, member ID, record or contract number" class="field max-w-md !mt-0">
            <x-button class="!mt-0">Search</x-button>
        </form>
    </x-card>

    <x-card accent="sky" :title="($total ?? count($patients)).' patient(s)'" :padding="false">
        @if (empty($patients))
            <x-empty icon="M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z" color="sky">No patients found.</x-empty>
        @else
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">Name</th><th class="px-5 py-2.5">Birth date</th><th class="px-5 py-2.5">Gender</th><th class="px-5 py-2.5">Identifiers</th><th></th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @foreach ($patients as $p)
                        <tr class="transition duration-150 hover:bg-sky-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-3"><a class="font-medium text-sky-700 hover:underline dark:text-sky-300" href="{{ route('patients.show', $p['id']) }}">{{ Fhir::name($p) }}</a>@if (($p['active'] ?? true) === false) <x-badge value="cancelled" class="ml-2">Disabled</x-badge>@endif</td>
                            <td class="px-5 py-3 tabular-nums">{{ Fhir::date($p['birthDate'] ?? null) }}</td>
                            <td class="px-5 py-3 capitalize">{{ $p['gender'] ?? '—' }}</td>
                            <td class="px-5 py-3 font-mono text-xs text-slate-500 dark:text-slate-400">
                                @foreach ($p['identifier'] ?? [] as $i){{ $i['value'] ?? '' }}@if (! $loop->last), @endif @endforeach
                            </td>
                            <td class="px-5 py-3 text-right whitespace-nowrap">
                                <a class="text-xs font-medium text-sky-700 hover:underline dark:text-sky-300" href="{{ route('eligibility.create', ['patient' => $p['id']]) }}">Eligibility</a>
                                <span class="text-slate-300 dark:text-slate-600">·</span>
                                <a class="text-xs font-medium text-sky-700 hover:underline dark:text-sky-300" href="{{ route('claims.create', ['patient' => $p['id']]) }}">New claim</a>
                            </td>
                        </tr>
                    @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
