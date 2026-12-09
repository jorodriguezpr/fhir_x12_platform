{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="Dashboard" subtitle="Eligibility, claims and payments across the connected plans">
    <x-slot:actions>
        <x-button variant="secondary" href="{{ route('eligibility.create') }}">Check eligibility</x-button>
        <x-button href="{{ route('claims.create') }}">New claim</x-button>
    </x-slot:actions>

    @php
        // Each KPI gets its section color and a link to its page.
        $tiles = [
            'Patients'     => ['sky', 'patients.index', 'M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z'],
            'Eligibility'  => ['emerald', 'eligibility.index', 'M9 12l2 2 4-4m5.6-4.8A11.9 11.9 0 0112 3a11.9 11.9 0 01-8.6 3.2A12 12 0 0012 21a12 12 0 008.6-14.8z'],
            'Claims'       => ['violet', 'claims.index', 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2'],
            'Claims paid'  => ['amber', 'payments.index', 'M17 9V7a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2m2 4h10a2 2 0 002-2v-6a2 2 0 00-2-2H9a2 2 0 00-2 2v6a2 2 0 002 2zm7-5a2 2 0 11-4 0 2 2 0 014 0z'],
            'Providers'    => ['rose', 'directory.providers', 'M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5'],
            'Plans'        => ['indigo', 'directory.organizations', 'M3 21h18M5 21V7l7-4 7 4v14M9 21v-4h6v4'],
        ];
    @endphp
    <div class="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-6">
        @foreach ($counts as $label => $n)
            @php($tile = $tiles[$label] ?? $tiles['Claims'])
            <x-stat :label="$label" :value="number_format($n)" :color="$tile[0]" :href="route($tile[1])" :icon="$tile[2]"/>
        @endforeach
    </div>

    <x-card title="Latest claims" accent="violet" :padding="false">
        <x-slot:actions><a href="{{ route('claims.index') }}" class="text-sm font-medium text-brand-700 hover:underline dark:text-brand-300">All claims</a></x-slot:actions>
        @include('claims._table', ['claims' => $claims, 'included' => $included, 'responsesByClaim' => $responsesByClaim])
    </x-card>
</x-layouts.app>
