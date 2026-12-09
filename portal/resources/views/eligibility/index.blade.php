{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    use App\Support\Fhir;
    use App\Http\Controllers\PatientController;
    use App\Http\Controllers\EligibilityController;
@endphp
<x-layouts.app title="Eligibility" subtitle="CoverageEligibilityRequest / CoverageEligibilityResponse">
    <x-slot:actions><x-button href="{{ route('eligibility.create') }}">Check eligibility</x-button></x-slot:actions>

    <x-card accent="emerald">
        <form method="GET" action="{{ route('eligibility.index') }}" class="flex flex-wrap items-center gap-2">
            <select name="by" aria-label="Search by" class="field !mt-0 w-auto">
                @foreach (EligibilityController::SEARCH_BY as $code => $label)
                    <option value="{{ $code }}" @selected($by === $code)>{{ $label }}</option>
                @endforeach
            </select>
            <input name="q" value="{{ old('q', $q) }}" placeholder="Name, member ID, contract or record number" maxlength="64" class="field !mt-0 min-w-0 flex-1 sm:max-w-sm">
            <x-button class="!mt-0">Search</x-button>
            @if ($q !== '')<x-button variant="secondary" class="!mt-0" href="{{ route('eligibility.index') }}">Show all</x-button>@endif
        </form>
        @error('q')<p class="mt-2 text-sm text-rose-700 dark:text-rose-300">{{ $message }}</p>@enderror
        @if ($q !== '')<p class="mt-2 text-xs text-slate-500 dark:text-slate-400">{{ count($responses) }} eligibility check(s) matching {{ $by === 'any' ? 'name, member ID, contract or record number' : strtolower(EligibilityController::SEARCH_BY[$by]) }} “<span class="font-mono">{{ $q }}</span>”{{ count($responses) >= 50 ? ' (the latest 50 shown)' : '' }}.</p>@endif
        @if ($tooMany)<p class="mt-1 text-xs text-amber-700 dark:text-amber-300">More than {{ EligibilityController::MAX_PATIENTS }} patients match; only the first {{ EligibilityController::MAX_PATIENTS }} were searched. Type more of the name or the full number.</p>@endif
    </x-card>

    <x-card accent="emerald" :padding="false">
        @if (empty($responses))
            <x-empty icon="M9 12l2 2 4-4m5.6-4.8A11.9 11.9 0 0112 3a11.9 11.9 0 01-8.6 3.2A12 12 0 0012 21a12 12 0 008.6-14.8z" color="emerald">{{ $q !== '' ? 'No eligibility checks found for that search.' : 'No eligibility checks yet.' }}</x-empty>
        @else
            <div class="overflow-x-auto">
                <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                    <thead class="table-head">
                    <tr><th class="px-5 py-2.5">When</th><th class="px-5 py-2.5">Patient</th><th class="px-5 py-2.5">Member ID</th><th class="px-5 py-2.5">Contract no.</th><th class="px-5 py-2.5">Record no.</th><th class="px-5 py-2.5">Plan</th><th class="px-5 py-2.5">Result</th><th class="px-5 py-2.5">Details</th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                    @foreach ($responses as $r)
                        @php($eligible = collect($r['insurance'] ?? [])->contains(fn ($i) => $i['inforce'] ?? false))
                        <tr class="transition duration-150 hover:bg-emerald-50/50 dark:hover:bg-white/5">
                            <td class="px-5 py-3 tabular-nums"><a class="text-emerald-700 hover:underline dark:text-emerald-300" href="{{ route('eligibility.show', $r['id']) }}">{{ Fhir::date($r['created'] ?? null, true) }}</a></td>
                            @php($pat = $included[$r['patient']['reference'] ?? ''] ?? null)
                            <td class="px-5 py-3">{{ Fhir::name($pat) }}</td>
                            <td class="px-5 py-3 font-mono text-xs">{{ collect($r['insurance'] ?? [])->map(fn ($i) => $memberIds[$i['coverage']['reference'] ?? ''] ?? null)->filter()->unique()->implode(', ') ?: '—' }}</td>
                            <td class="px-5 py-3 font-mono text-xs">{{ Fhir::identifier($pat, PatientController::CONTRACT_NUMBER) ?? '—' }}</td>
                            <td class="px-5 py-3 font-mono text-xs">{{ Fhir::identifier($pat, PatientController::RECORD_NUMBER) ?? '—' }}</td>
                            <td class="px-5 py-3">{{ Fhir::name($included[$r['insurer']['reference'] ?? ''] ?? null) }}</td>
                            <td class="px-5 py-3"><x-badge :value="$eligible ? 'in-force' : 'not-in-force'">{{ $eligible ? 'Eligible' : 'Not eligible' }}</x-badge></td>
                            <td class="px-5 py-3 text-xs text-slate-500 dark:text-slate-400">{{ $r['disposition'] ?? '' }}</td>
                        </tr>
                    @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
