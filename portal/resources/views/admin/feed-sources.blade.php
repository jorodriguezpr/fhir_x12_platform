{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="Feed sources" subtitle="Insurers' eligibility tables the platform keeps in sync">
    @include('admin.partials.platform-tabs', ['tab' => 'feeds'])

    @if ($configured)
        <div class="mb-6 rounded-xl border border-amber-200/70 bg-amber-50 p-4 text-sm text-amber-900 dark:border-amber-500/20 dark:bg-amber-500/10 dark:text-amber-200">
            <p>The FHIR server still takes its feed sources from its configuration file ({{ implode(', ', array_column($configured, 'name')) }}).
                Manage them here instead: their settings are copied to this page; then enter each password.</p>
            <form method="POST" action="{{ route('admin.feeds.sources.take-over') }}" class="mt-3">@csrf<x-button variant="secondary">Manage them on this page</x-button></form>
        </div>
    @endif

    <x-card title="Sources" accent="emerald">
        <x-slot:actions><x-button :href="route('admin.feeds.sources.create')">Add a source</x-button></x-slot:actions>
        <p class="mb-4 text-xs text-slate-500 dark:text-slate-400">One per insurance company: its SQL Server, database and eligibility table. Changes apply at the next run, without a restart.
            Schedules and Run now are on the <a href="{{ route('admin.index') }}" class="underline">Overview</a>.</p>
        @if (! $feeds)
            <p class="text-sm text-slate-600 dark:text-slate-300">No sources yet.</p>
        @else
            <div class="overflow-x-auto">
                <table class="w-full text-left text-sm">
                    <thead class="text-xs uppercase tracking-wide text-slate-500 dark:text-slate-400">
                        <tr><th class="py-2 pr-4 font-medium">Name</th><th class="py-2 pr-4 font-medium">Insurance company</th><th class="py-2 pr-4 font-medium">Table</th>
                            <th class="py-2 pr-4 font-medium">State</th><th class="py-2 font-medium"></th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/10">
                        @foreach ($feeds as $f)
                            <tr class="align-top">
                                <td class="py-2 pr-4 font-mono text-xs">{{ $f['name'] }}</td>
                                <td class="py-2 pr-4">{{ $insurers[$f['insurer']] ?? $f['insurer'] }}</td>
                                <td class="py-2 pr-4 font-mono text-xs">{{ $f['server'] }}{{ $f['port'] ? ':'.$f['port'] : '' }} / {{ $f['database'] }} / {{ $f['table'] }}
                                    <div class="font-sans text-slate-500 dark:text-slate-400">login {{ $f['username'] }} · safety limit {{ $f['maxEndPercent'] }}%</div></td>
                                <td class="py-2 pr-4">
                                    @if ($f['enabled'] ?? true)<x-badge value="active">enabled</x-badge>@else<x-badge value="draft">disabled</x-badge>@endif
                                    @unless ($f['passwordSet'])<div class="mt-1"><x-badge value="error">no password</x-badge></div>@endunless
                                </td>
                                <td class="py-2">
                                    <div class="flex flex-wrap justify-end gap-2">
                                        <form method="POST" action="{{ route('admin.feeds.sources.test', $f['name']) }}">@csrf<x-button variant="secondary">Test</x-button></form>
                                        <x-button variant="secondary" :href="route('admin.feeds.sources.edit', $f['name'])">Edit</x-button>
                                        <form method="POST" action="{{ route('admin.feeds.sources.toggle', $f['name']) }}">@csrf<x-button variant="secondary">{{ ($f['enabled'] ?? true) ? 'Disable' : 'Enable' }}</x-button></form>
                                        <form method="POST" action="{{ route('admin.feeds.sources.destroy', $f['name']) }}" onsubmit="return confirm('Remove the feed source {{ $f['name'] }}? Its patients and coverages stay.')">
                                            @csrf @method('DELETE')<x-button variant="danger">Remove</x-button></form>
                                    </div>
                                </td>
                            </tr>
                        @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
