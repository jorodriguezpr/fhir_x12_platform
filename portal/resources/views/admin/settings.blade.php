{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php($v = fn ($key, $default) => old($key, data_get($s, $key, $default)))
<x-layouts.app title="Settings" subtitle="Addresses, HTTPS and browser access of the platform">
    @include('admin.partials.platform-tabs', ['tab' => 'settings'])

    <x-card title="Apps" accent="sky">
        <p class="mb-3 text-xs text-slate-500 dark:text-slate-400">Settings revision {{ $s['revision'] }}@if ($s['updatedAt']), saved {{ substr($s['updatedAt'], 0, 16) }} UTC by {{ $s['updatedBy'] }}@endif.
            The portal applies saved settings at once; the other apps read them when they start.</p>
        <ul class="divide-y divide-slate-100 text-sm dark:divide-white/10">
            @foreach ($apps as $a)
                <li class="flex flex-wrap items-center justify-between gap-3 py-2">
                    <div class="font-medium">{{ $a['label'] }}</div>
                    <div class="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
                        @if ($a['status'])
                            <span>started {{ substr($a['status']['startedAt'] ?? '', 0, 16) }} UTC · revision {{ $a['status']['settingsRevision'] ?? 0 }} · {{ ($a['status']['tls'] ?? false) ? (($a['status']['platformCertificate'] ?? $a['status']['tls']) ? 'HTTPS, platform certificate' : 'HTTPS, own certificate') : 'HTTP' }}</span>
                            @if ($a['restart'])<x-badge value="pending">restart to apply revision {{ $s['revision'] }}</x-badge>@else<x-badge value="active">up to date</x-badge>@endif
                        @else
                            <x-badge value="draft">not started with the platform folder yet</x-badge>
                        @endif
                    </div>
                </li>
            @endforeach
        </ul>
    </x-card>

    <form method="POST" action="{{ route('admin.settings.save') }}" class="mt-6 space-y-6">
        @csrf
        <x-card title="Public addresses" accent="brand">
            <p class="mb-4 text-xs text-slate-500 dark:text-slate-400">What people and partner systems use. With HTTPS on, the FHIR server, Keycloak and the gateway listen on the port of their
                https:// address, and the certificate must cover every host name here.</p>
            <div class="grid gap-4 md:grid-cols-2">
                @foreach (['portal' => 'Portal', 'fhirServer' => 'FHIR server (API base)', 'keycloak' => 'Keycloak (sign-in)', 'gateway' => 'X12 gateway (CORE endpoint)'] as $k => $label)
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">{{ $label }}</span>
                        <input name="addresses[{{ $k }}]" value="{{ $v("addresses.$k", '') }}" class="field font-mono text-xs" required>
                    </label>
                @endforeach
            </div>
        </x-card>

        <x-card title="HTTPS" accent="emerald">
            <div class="grid gap-4 md:grid-cols-2">
                <label class="flex items-start gap-3 text-sm">
                    <input type="hidden" name="tls_enabled" value="0">
                    <input type="checkbox" name="tls_enabled" value="1" class="mt-1" @checked($v('tls.enabled', false))>
                    <span><span class="font-medium text-slate-700 dark:text-slate-200">Serve HTTPS with the platform certificate</span>
                        <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">FHIR server, Keycloak and X12 gateway. @unless ($hasCertificate) Install a certificate first. @endunless
                            The portal is served over HTTPS by IIS, Apache or nginx with the same certificate files.</span></span>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Warn this many days before the certificate expires</span>
                    <input type="number" name="warn_days" min="1" max="365" value="{{ $v('tls.warnDays', 30) }}" class="field">
                </label>
            </div>
        </x-card>

        <x-card title="Browser access (CORS)" accent="violet">
            <label class="block text-sm">
                <span class="font-medium text-slate-700 dark:text-slate-200">Web applications allowed to call the FHIR API from a browser</span>
                <textarea name="cors" rows="3" class="field font-mono text-xs">{{ old('cors', implode("\n", $s['cors']['allowedOrigins'])) }}</textarea>
                <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">One origin per line (https://app.example.org, no path), or * for any. Calls still need a valid token.</span>
            </label>
        </x-card>

        <x-card title="Internal addresses" accent="slate">
            <p class="mb-4 text-xs text-slate-500 dark:text-slate-400">How the apps reach each other on this server: plain HTTP on localhost, never exposed. Change only if a port is taken.</p>
            <div class="grid gap-4 md:grid-cols-2">
                @foreach (['fhirServer' => 'FHIR server', 'keycloak' => 'Keycloak'] as $k => $label)
                    <label class="block text-sm">
                        <span class="font-medium text-slate-700 dark:text-slate-200">{{ $label }}</span>
                        <input name="internal[{{ $k }}]" value="{{ $v("internal.$k", '') }}" class="field font-mono text-xs" required>
                    </label>
                @endforeach
            </div>
        </x-card>

        <div class="flex justify-end"><x-button>Save settings</x-button></div>
    </form>

    @if ($audit)
        <x-card title="Recent changes" accent="slate" class="mt-6">
            <ul class="divide-y divide-slate-100 text-sm dark:divide-white/10">
                @foreach ($audit as $a)
                    <li class="flex flex-wrap justify-between gap-2 py-1.5"><span><span class="font-medium">{{ $a['action'] }}</span> <span class="text-slate-500 dark:text-slate-400">{{ $a['detail'] }}</span></span>
                        <span class="text-xs text-slate-500 dark:text-slate-400">{{ substr($a['at'], 0, 16) }} UTC · {{ $a['user'] }}</span></li>
                @endforeach
            </ul>
        </x-card>
    @endif
</x-layouts.app>
