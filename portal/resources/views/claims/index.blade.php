{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="Claims" subtitle="Claims and pre-authorizations with their adjudication (ClaimResponse)">
    <x-slot:actions><x-button href="{{ route('claims.create') }}">New claim</x-button></x-slot:actions>

    <x-card accent="violet">
        <form method="GET" class="flex flex-wrap items-end gap-3 text-sm">
            <label class="block">
                <span class="text-xs font-medium text-slate-600 dark:text-slate-400">Status</span>
                <select name="status" class="field !mt-0 w-auto">
                    <option value="">Any</option>
                    @foreach (['active', 'cancelled', 'draft', 'entered-in-error'] as $s)<option @selected(($filters['status'] ?? '') === $s)>{{ $s }}</option>@endforeach
                </select>
            </label>
            <label class="block">
                <span class="text-xs font-medium text-slate-600 dark:text-slate-400">Kind</span>
                <select name="use" class="field !mt-0 w-auto">
                    <option value="">Any</option>
                    @foreach (['claim' => 'Claim', 'preauthorization' => 'Pre-authorization', 'predetermination' => 'Predetermination'] as $v => $l)<option value="{{ $v }}" @selected(($filters['use'] ?? '') === $v)>{{ $l }}</option>@endforeach
                </select>
            </label>
            <x-button variant="secondary">Filter</x-button>
        </form>
    </x-card>

    <x-card accent="violet" :padding="false">
        @include('claims._table')
    </x-card>
</x-layouts.app>
