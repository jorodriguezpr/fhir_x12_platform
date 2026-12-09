{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php($when = fn ($info) => $info && $info['setAt'] ? substr($info['setAt'], 0, 16).' UTC by '.($info['setBy'] ?? '—') : null)
<x-layouts.app title="Connections" subtitle="Databases and sign-in secrets of the platform">
    @include('admin.partials.platform-tabs', ['tab' => 'connections'])

    @if ($restart)
        <div class="mb-6 rounded-xl border border-amber-200/70 bg-amber-50 p-3 text-sm text-amber-900 dark:border-amber-500/20 dark:bg-amber-500/10 dark:text-amber-200">
            Saved changes wait for a restart of the FHIR server (see <a href="{{ route('admin.settings') }}" class="underline">Settings → Apps</a>).</div>
    @endif
    @if ($shown)
        <div class="mb-6 rounded-xl border border-emerald-200/70 bg-emerald-50 p-4 text-sm text-emerald-900 dark:border-emerald-500/20 dark:bg-emerald-500/10 dark:text-emerald-200">
            <p class="font-medium">New secret of {{ $shown['client'] }} (shown once):</p>
            <p class="mt-1 select-all font-mono text-xs">{{ $shown['secret'] }}</p>
            <p class="mt-1 text-xs">{{ $shown['note'] }}</p>
        </div>
    @endif

    <div class="grid gap-6 lg:grid-cols-2">
        @foreach ($databases as $key => $db)
            <x-card :title="$db['label']" accent="brand">
                <x-slot:actions>@if ($db['managed'])<x-badge value="active">managed here</x-badge>@else<x-badge value="draft">configuration file</x-badge>@endif</x-slot:actions>
                <p class="mb-4 text-xs text-slate-500 dark:text-slate-400">{{ $db['help'] }} Applied when the FHIR server restarts.</p>
                <form method="POST" action="{{ route('admin.connections.database', $key) }}" class="grid gap-3 md:grid-cols-3">
                    @csrf
                    <label class="block text-sm md:col-span-2"><span class="font-medium text-slate-700 dark:text-slate-200">SQL Server</span>
                        <input name="server" value="{{ old('server', $db['c']['server']) }}" required class="field font-mono text-xs"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Port</span>
                        <input name="port" type="number" value="{{ old('port', $db['c']['port']) }}" class="field"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Database</span>
                        <input name="database" value="{{ old('database', $db['c']['database']) }}" required class="field font-mono text-xs"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Login</span>
                        <input name="username" value="{{ old('username', $db['c']['username']) }}" required class="field font-mono text-xs" autocomplete="off"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Password</span>
                        <input name="password" type="password" class="field" autocomplete="new-password" placeholder="{{ $db['password'] ? 'set: leave empty to keep' : '' }}"></label>
                    <div class="space-y-1 text-sm md:col-span-3">
                        <label class="flex items-center gap-2"><input type="hidden" name="encrypt" value="0"><input type="checkbox" name="encrypt" value="1" @checked($db['c']['encrypt'])> Encrypt the connection</label>
                        <label class="flex items-center gap-2"><input type="hidden" name="trust_server_certificate" value="0"><input type="checkbox" name="trust_server_certificate" value="1" @checked($db['c']['trustServerCertificate'])> Trust the server's certificate without checking</label>
                    </div>
                    @if ($when($db['password']))<p class="text-xs text-slate-500 dark:text-slate-400 md:col-span-3">Password set {{ $when($db['password']) }}.</p>@endif
                    <div class="flex flex-wrap gap-2 md:col-span-3"><x-button>Save</x-button></div>
                </form>
                @if ($db['managed'])
                    <div class="mt-3 flex flex-wrap gap-2">
                        <form method="POST" action="{{ route('admin.connections.test', $key) }}">@csrf<x-button variant="secondary">Test</x-button></form>
                        <form method="POST" action="{{ route('admin.connections.remove', $key) }}" onsubmit="return confirm('Use the FHIR server configuration file for this connection again?')">
                            @csrf @method('DELETE')<x-button variant="secondary">Stop managing here</x-button></form>
                    </div>
                @endif
            </x-card>
        @endforeach
    </div>

    <x-card title="Sign-in client secrets" accent="violet" class="mt-6">
        @unless ($keycloak)
            <p class="text-sm text-slate-600 dark:text-slate-300">Rotation needs the platform's Keycloak administration client: run
                <span class="font-mono text-xs">php artisan platform:keycloak-setup</span> once (see X12 partners).</p>
        @else
            <p class="mb-3 text-xs text-slate-500 dark:text-slate-400">Rotating has Keycloak generate a new secret; the old one stops working at once. The apps on this server pick up the new one by themselves.</p>
            <ul class="divide-y divide-slate-100 text-sm dark:divide-white/10">
                @foreach ($clients as $id => $c)
                    <li class="flex flex-wrap items-center justify-between gap-3 py-2">
                        <div><div class="font-medium">{{ $c['label'] }} <span class="font-mono text-xs text-slate-500">{{ $id }}</span></div>
                            <div class="text-xs text-slate-500 dark:text-slate-400">Used by {{ $c['users'] }}; applied {{ $c['applied'] }}.
                                {{ $when($c['last']) ? 'Last rotated '.$when($c['last']).'.' : 'Not rotated from this page yet.' }}</div></div>
                        <form method="POST" action="{{ route('admin.connections.rotate', $id) }}" onsubmit="return confirm('Rotate the secret of {{ $id }}? The current secret stops working at once.')">
                            @csrf<x-button variant="secondary">Rotate</x-button></form>
                    </li>
                @endforeach
            </ul>
        @endunless
    </x-card>
</x-layouts.app>
