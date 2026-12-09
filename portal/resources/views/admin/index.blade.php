{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="Administration" subtitle="Platform status and data loading">
    @include('admin.partials.platform-tabs', ['tab' => 'overview'])
    @if ($expiring)
        <div class="mb-6 rounded-xl border border-amber-200/70 bg-amber-50 p-3 text-sm text-amber-900 dark:border-amber-500/20 dark:bg-amber-500/10 dark:text-amber-200">
            The platform certificate {{ $expiring['daysLeft'] < 0 ? 'has expired' : 'expires in '.$expiring['daysLeft'].' days' }} ({{ substr($expiring['notAfter'], 0, 10) }}).
            <a href="{{ route('admin.certificate') }}" class="font-medium underline">Install the renewed certificate</a>.
        </div>
    @endif
    <div class="grid gap-6 lg:grid-cols-2">
        <x-card title="FHIR server" accent="slate">
            <dl class="space-y-2 text-sm">
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Address</dt><dd class="font-mono text-xs">{{ config('fhir.base_url') }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Software</dt><dd>{{ $metadata['software']['name'] ?? '—' }} {{ $metadata['software']['version'] ?? '' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">FHIR version</dt><dd>{{ $metadata['fhirVersion'] ?? '—' }}</dd></div>
                <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Token issuer</dt><dd class="max-w-64 truncate font-mono text-xs">{{ $smart['issuer'] ?? '—' }}</dd></div>
            </dl>
        </x-card>

        <x-card title="Load the payer database" accent="brand">
            <p class="text-sm text-slate-600 dark:text-slate-300">Copies organizations, providers, patients, coverage, eligibility, claims and their responses from the payer
                database into the FHIR store. Safe to run again: only records that are not in the FHIR store yet are added; records already there are kept exactly as they are (changes made in the portal are never overwritten).</p>
            <form method="POST" action="{{ route('admin.import') }}" class="mt-4">
                @csrf
                <x-button>Run import</x-button>
            </form>
            @if ($result)
                <div class="mt-4 rounded-xl border border-brand-200/70 bg-brand-50 p-3 text-sm dark:border-brand-500/20 dark:bg-brand-500/10">
                    <div class="font-medium text-brand-800 dark:text-brand-200">{{ $result['created'] }} created · {{ $result['existing'] ?? 0 }} already there (kept)</div>
                    <div class="mt-1 text-xs text-brand-700 dark:text-brand-300">@foreach ($result['types'] as $t => $n){{ $t }} {{ $n }}@if (! $loop->last) · @endif @endforeach</div>
                </div>
            @endif
        </x-card>
    </div>

    <x-card title="Eligibility feeds" accent="emerald" class="mt-6">
        <p class="text-sm text-slate-600 dark:text-slate-300">Each insurance company keeps its active members in an eligibility table in its own SQL Server database.
            A sync reads the whole table: new members are added, changed data is updated (the insurer's table wins), and members no longer in the
            table have their coverage ended today. If a sync would end more than the source's safety limit, nothing is ended and the run is marked as a warning.</p>

        @if ($feedError)
            <div class="mt-4 rounded-xl border border-rose-200/70 bg-rose-50 p-3 text-sm text-rose-800 dark:border-rose-500/20 dark:bg-rose-500/10 dark:text-rose-200">{{ $feedError }}</div>
        @elseif (empty($feeds['sources']))
            <div class="mt-4 rounded-xl border border-slate-200/70 bg-slate-50 p-3 text-sm text-slate-600 dark:border-white/10 dark:bg-slate-800/50 dark:text-slate-300">
                No eligibility feeds are set up. Add one per insurance company under <span class="font-mono text-xs">eligibility-feed.sources</span>
                in the FHIR server's <span class="font-mono text-xs">config/secrets.yaml</span> (see docs/ELIGIBILITY-FEED.md) and restart it.</div>
        @endif

        <div class="mt-4 space-y-4">
            @foreach ($feeds['sources'] as $s)
                <div class="rounded-xl border border-slate-200/70 p-4 dark:border-white/10">
                    <div class="flex flex-wrap items-start justify-between gap-3">
                        <div>
                            <div class="flex items-center gap-2">
                                <span class="font-mono text-sm font-semibold text-slate-900 dark:text-slate-100">{{ $s['name'] }}</span>
                                @if ($s['running'] ?? false)<x-badge value="running">running</x-badge>@elseif ($s['queued'] ?? false)<x-badge value="queued">waiting to run</x-badge>@endif
                            </div>
                            <div class="mt-1 text-sm text-slate-600 dark:text-slate-300">{{ $s['insurerName'] ?? $s['insurer'] }}
                                <span class="text-slate-400">·</span> <span class="font-mono text-xs">{{ $s['table'] }}</span>
                                <span class="text-slate-400">·</span> <span class="text-xs">safety limit {{ $s['maxEndPercent'] }}%</span></div>
                        </div>
                        <form method="POST" action="{{ route('admin.feeds.run', $s['name']) }}">
                            @csrf
                            <x-button :disabled="($s['running'] ?? false) || ($s['queued'] ?? false) || isset($s['problem'])">Run now</x-button>
                        </form>
                    </div>
                    @isset($s['problem'])
                        <div class="mt-3 rounded-lg bg-rose-50 p-2 text-sm text-rose-800 dark:bg-rose-500/10 dark:text-rose-200">{{ $s['problem'] }}</div>
                    @endisset
                    <dl class="mt-3 grid gap-2 text-sm sm:grid-cols-3">
                        <div><dt class="text-xs text-slate-500 dark:text-slate-400">Schedule</dt><dd>{{ $s['label'] }}</dd></div>
                        <div><dt class="text-xs text-slate-500 dark:text-slate-400">Last run</dt><dd>{{ \App\Support\Fhir::date($s['lastRun'] ?? null, true) }}</dd></div>
                        <div><dt class="text-xs text-slate-500 dark:text-slate-400">Next run</dt><dd>{{ isset($s['nextRun']) ? \App\Support\Fhir::date($s['nextRun'], true) : 'manual' }}</dd></div>
                    </dl>
                    <form method="POST" action="{{ route('admin.feeds.schedule', $s['name']) }}" class="mt-3 flex flex-wrap items-end gap-3">
                        @csrf
                        <label class="block text-sm">
                            <span class="font-medium text-slate-700 dark:text-slate-200">Runs</span>
                            <select name="choice" class="field">
                                @foreach (\App\Support\EligibilityFeeds::LABELS as $key => $label)
                                    <option value="{{ $key }}" @selected($s['choice'] === $key)>{{ $label }}</option>
                                @endforeach
                                @if ($s['choice'] === 'custom')<option value="custom" selected disabled>{{ $s['label'] }}</option>@endif
                            </select>
                        </label>
                        <label class="block text-sm">
                            <span class="font-medium text-slate-700 dark:text-slate-200">Time (daily)</span>
                            <input type="time" name="time" value="{{ $s['time'] }}" class="field">
                        </label>
                        <x-button variant="secondary">Save schedule</x-button>
                    </form>
                </div>
            @endforeach
        </div>

        @if (! empty($feeds['runs']))
            <h3 class="mt-6 text-sm font-semibold text-slate-900 dark:text-slate-100">Recent runs</h3>
            <div class="mt-2 overflow-x-auto">
                <table class="w-full text-left text-sm">
                    <thead class="text-xs uppercase tracking-wide text-slate-500 dark:text-slate-400">
                        <tr><th class="py-2 pr-4 font-medium">Started</th><th class="py-2 pr-4 font-medium">Feed</th><th class="py-2 pr-4 font-medium">By</th>
                            <th class="py-2 pr-4 font-medium">Result</th><th class="py-2 font-medium">Changes</th></tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100 dark:divide-white/10">
                        @foreach ($feeds['runs'] as $r)
                            <tr class="align-top">
                                <td class="whitespace-nowrap py-2 pr-4">{{ \App\Support\Fhir::date($r['start'] ?? null, true) }}</td>
                                <td class="py-2 pr-4 font-mono text-xs">{{ $r['source'] ?? '' }}</td>
                                <td class="py-2 pr-4">{{ $r['user'] ?? '' }}<div class="text-xs text-slate-500 dark:text-slate-400">{{ $r['trigger'] ?? '' }}</div></td>
                                <td class="py-2 pr-4"><x-badge :value="$r['outcome'] ?? 'unknown'" /></td>
                                <td class="py-2">
                                    <div>{{ $r['rows'] ?? 0 }} rows · {{ $r['patientsCreated'] ?? 0 }} new / {{ $r['patientsUpdated'] ?? 0 }} updated members ·
                                        {{ $r['coveragesCreated'] ?? 0 }} new / {{ $r['coveragesUpdated'] ?? 0 }} updated / {{ $r['coveragesEnded'] ?? 0 }} ended coverages ·
                                        {{ $r['unchanged'] ?? 0 }} unchanged @if (($r['rejected'] ?? 0) > 0)· <span class="text-rose-700 dark:text-rose-300">{{ $r['rejected'] }} rejected</span>@endif</div>
                                    <div class="text-xs text-slate-500 dark:text-slate-400">{{ $r['message'] ?? '' }}</div>
                                    @if (! empty($r['errors']))
                                        <details class="mt-1 text-xs">
                                            <summary class="cursor-pointer text-slate-600 dark:text-slate-300">Rows not applied ({{ count($r['errors']) }})</summary>
                                            <ul class="mt-1 list-inside list-disc space-y-0.5 text-slate-600 dark:text-slate-300">@foreach ($r['errors'] as $e)<li>{{ $e }}</li>@endforeach</ul>
                                        </details>
                                    @endif
                                </td>
                            </tr>
                        @endforeach
                    </tbody>
                </table>
            </div>
        @endif
    </x-card>
</x-layouts.app>
