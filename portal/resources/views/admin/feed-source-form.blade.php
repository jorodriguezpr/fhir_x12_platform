{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php($v = fn ($k, $field) => old($k, $feed[$field]))
<x-layouts.app :title="$isNew ? 'Add a feed source' : 'Feed source '.$feed['name']" subtitle="An insurer's eligibility table">
    @include('admin.partials.platform-tabs', ['tab' => 'feeds'])
    <form method="POST" action="{{ $isNew ? route('admin.feeds.sources.store') : route('admin.feeds.sources.update', $feed['name']) }}" class="space-y-6">
        @csrf
        @unless ($isNew) @method('PUT') @endunless
        <x-card title="Insurer" accent="emerald">
            <div class="grid gap-4 md:grid-cols-2">
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Name</span>
                    @if ($isNew)
                        <input name="name" value="{{ old('name') }}" required class="field font-mono" placeholder="bayshore">
                        <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">Lower-case letters, digits, hyphens. Permanent: it is part of the records the feed keeps.</span>
                    @else
                        <div class="field font-mono">{{ $feed['name'] }}</div>
                    @endif
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Insurance company</span>
                    <select name="insurer" required class="field">
                        <option value="">Choose…</option>
                        @foreach ($insurers as $ref => $label)<option value="{{ $ref }}" @selected($v('insurer', 'insurer') === $ref)>{{ $label }}</option>@endforeach
                        @if ($feed['insurer'] && ! isset($insurers[$feed['insurer']]))<option value="{{ $feed['insurer'] }}" selected>{{ $feed['insurer'] }}</option>@endif
                    </select>
                </label>
            </div>
        </x-card>
        <x-card title="Connection" accent="brand">
            <div class="grid gap-4 md:grid-cols-3">
                <label class="block text-sm md:col-span-2"><span class="font-medium text-slate-700 dark:text-slate-200">SQL Server</span>
                    <input name="server" value="{{ $v('server', 'server') }}" required class="field font-mono text-xs" placeholder="dbhost or dbhost\INSTANCE"></label>
                <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Port</span>
                    <input name="port" type="number" value="{{ $v('port', 'port') }}" class="field" placeholder="1433"></label>
                <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Database</span>
                    <input name="database" value="{{ $v('database', 'database') }}" required class="field font-mono text-xs"></label>
                <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Table or view</span>
                    <input name="table" value="{{ $v('table', 'table') }}" required class="field font-mono text-xs"></label>
                <div class="space-y-2 pt-6 text-sm">
                    <label class="flex items-center gap-2"><input type="hidden" name="encrypt" value="0"><input type="checkbox" name="encrypt" value="1" @checked($v('encrypt', 'encrypt'))> Encrypt the connection</label>
                    <label class="flex items-center gap-2"><input type="hidden" name="trust_server_certificate" value="0"><input type="checkbox" name="trust_server_certificate" value="1" @checked($v('trust_server_certificate', 'trustServerCertificate'))> Trust the server's certificate without checking</label>
                </div>
                <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Login (read-only)</span>
                    <input name="username" value="{{ $v('username', 'username') }}" required class="field font-mono text-xs" autocomplete="off"></label>
                <label class="block text-sm md:col-span-2"><span class="font-medium text-slate-700 dark:text-slate-200">Password</span>
                    <input name="password" type="password" class="field" autocomplete="new-password" @if ($isNew) required @endif
                        placeholder="{{ $passwordSet ? 'set: leave empty to keep it' : '' }}">
                    <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">Stored encrypted; never shown again.</span></label>
            </div>
        </x-card>
        <x-card title="Sync" accent="amber">
            <div class="grid gap-4 md:grid-cols-2">
                <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Safety limit (%)</span>
                    <input name="max_end_percent" type="number" min="0" max="100" value="{{ $v('max_end_percent', 'maxEndPercent') }}" required class="field">
                    <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">A run that would end more of this insurer's active coverages than this ends none and reports a warning.</span></label>
                <label class="flex items-center gap-2 pt-6 text-sm"><input type="hidden" name="enabled" value="0"><input type="checkbox" name="enabled" value="1" @checked($v('enabled', 'enabled'))> Enabled (runs manually and on its schedule)</label>
            </div>
        </x-card>
        <div class="flex justify-end gap-2"><x-button variant="secondary" :href="route('admin.feeds.sources')">Cancel</x-button><x-button>Save</x-button></div>
    </form>
</x-layouts.app>
