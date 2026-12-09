{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php($date = fn ($v) => $v ? substr($v, 0, 10) : '—')
<x-layouts.app title="Certificate" subtitle="The TLS certificate of the FHIR server, the X12 gateway, Keycloak and the portal">
    @include('admin.partials.platform-tabs', ['tab' => 'certificate'])

    <div class="grid gap-6 lg:grid-cols-2">
        <x-card title="Installed certificate" accent="emerald">
            @if ($current)
                @php($state = $current['daysLeft'] < 0 ? 'error' : ($current['daysLeft'] < $warnDays ? 'pending' : 'active'))
                <div class="mb-3 flex flex-wrap items-center gap-2">
                    <x-badge :value="$state">{{ $current['daysLeft'] < 0 ? 'expired' : $current['daysLeft'].' days left' }}</x-badge>
                    @if ($current['selfSigned'])<x-badge value="pending">self-signed (testing only)</x-badge>@endif
                    @unless ($tls)<x-badge value="draft">TLS is off in Settings</x-badge>@endunless
                </div>
                <dl class="space-y-2 text-sm">
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">For</dt><dd class="text-right">{{ implode(', ', $current['names'] ?: [$current['subject']]) }}</dd></div>
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Issued by</dt><dd class="text-right">{{ $current['issuer'] }}</dd></div>
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Valid</dt><dd>{{ $date($current['notBefore']) }} → {{ $date($current['notAfter']) }}</dd></div>
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Key</dt><dd>{{ $current['keyType'] }} {{ $current['keyBits'] }} bits · chain of {{ $current['chainLength'] }}</dd></div>
                    <div class="flex justify-between gap-4"><dt class="text-slate-500 dark:text-slate-400">Installed</dt><dd>{{ $date($current['installedAt']) }} by {{ $current['installedBy'] ?? '—' }}</dd></div>
                    <div><dt class="text-slate-500 dark:text-slate-400">SHA-256 fingerprint</dt><dd class="mt-1 break-all font-mono text-xs">{{ $current['fingerprint'] }}</dd></div>
                </dl>
            @else
                <p class="text-sm text-slate-600 dark:text-slate-300">No certificate is installed yet. Upload one, or create a self-signed certificate to try HTTPS.</p>
            @endif
        </x-card>

        <x-card title="What each app is serving" accent="sky">
            <p class="mb-3 text-xs text-slate-500 dark:text-slate-400">Read from each public address now. A replaced certificate is picked up within about a minute; reload this page to check.</p>
            <ul class="divide-y divide-slate-100 text-sm dark:divide-white/10">
                @foreach ($endpoints as $e)
                    <li class="flex items-start justify-between gap-3 py-2">
                        <div><div class="font-medium">{{ $e['label'] }}</div><div class="font-mono text-xs text-slate-500 dark:text-slate-400">{{ $e['url'] }}</div></div>
                        <div class="text-right">
                            @if ($e['ok'])
                                @if ($current && $e['fingerprint'] === $current['fingerprint'])
                                    <x-badge value="active">installed certificate</x-badge>
                                @else
                                    <x-badge value="pending">other certificate</x-badge>
                                @endif
                                <div class="mt-1 text-xs text-slate-500 dark:text-slate-400">until {{ $date($e['notAfter']) }}</div>
                            @else
                                <x-badge value="draft">{{ $e['error'] }}</x-badge>
                            @endif
                        </div>
                    </li>
                @endforeach
            </ul>
        </x-card>
    </div>

    <div class="mt-6 grid gap-6 lg:grid-cols-2">
        <x-card title="Install a new certificate" accent="brand">
            <form method="POST" action="{{ route('admin.certificate.upload') }}" enctype="multipart/form-data" class="space-y-4">
                @csrf
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Certificate</span>
                    <input type="file" name="certificate" required class="field" accept=".pfx,.p12,.pem,.crt,.cer">
                    <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">A .pfx / .p12 file (certificate, chain and key together), or a PEM file with the certificate followed by its intermediate certificates.</span>
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Private key (PEM only)</span>
                    <input type="file" name="key" class="field" accept=".pem,.key">
                </label>
                <label class="block text-sm">
                    <span class="font-medium text-slate-700 dark:text-slate-200">Password</span>
                    <input type="password" name="password" autocomplete="off" class="field">
                    <span class="mt-1 block text-xs text-slate-500 dark:text-slate-400">Of the .pfx file, or of an encrypted private key. It is not stored.</span>
                </label>
                <p class="text-xs text-slate-500 dark:text-slate-400">Checked before it is installed: the key belongs to the certificate, the chain is in order, it is valid today,
                    and it covers every public host name ({{ implode(', ', $hosts) }}). The current certificate is kept and can be restored.</p>
                <x-button>Check and install</x-button>
            </form>
        </x-card>

        <x-card title="Testing" accent="amber">
            <p class="text-sm text-slate-600 dark:text-slate-300">A self-signed certificate for {{ implode(', ', $hosts) }}, valid one year. Browsers and partner systems
                show a warning for it: use it only to try HTTPS before the real certificate arrives.</p>
            <form method="POST" action="{{ route('admin.certificate.self-signed') }}" class="mt-4">
                @csrf
                <x-button variant="secondary">Create and install a self-signed certificate</x-button>
            </form>
            <p class="mt-4 text-xs text-slate-500 dark:text-slate-400">The files are in <span class="font-mono">{{ $home }}/certs/current</span>
                (fullchain.pem, privkey.pem, certificate.pfx). From a script or a renewal tool:
                <span class="font-mono">php artisan platform:certificate install &lt;file&gt;</span>.</p>
        </x-card>
    </div>

    @if ($history)
        <x-card title="Earlier certificates" accent="slate" class="mt-6">
            <table class="w-full text-left text-sm">
                <thead class="text-xs uppercase tracking-wide text-slate-500 dark:text-slate-400">
                    <tr><th class="py-2 pr-4 font-medium">Replaced</th><th class="py-2 pr-4 font-medium">For</th><th class="py-2 pr-4 font-medium">Valid until</th><th class="py-2 font-medium"></th></tr>
                </thead>
                <tbody class="divide-y divide-slate-100 dark:divide-white/10">
                    @foreach ($history as $h)
                        <tr>
                            <td class="py-2 pr-4 font-mono text-xs">{{ substr($h['id'], 0, 4) }}-{{ substr($h['id'], 4, 2) }}-{{ substr($h['id'], 6, 2) }} {{ substr($h['id'], 9, 2) }}:{{ substr($h['id'], 11, 2) }} UTC</td>
                            <td class="py-2 pr-4">{{ implode(', ', $h['names'] ?: [$h['subject']]) }}@if ($h['selfSigned']) <span class="text-xs text-slate-500">(self-signed)</span>@endif</td>
                            <td class="py-2 pr-4">{{ $date($h['notAfter']) }}@if ($h['daysLeft'] < 0) <span class="text-xs text-rose-600">expired</span>@endif</td>
                            <td class="py-2 text-right">
                                @if ($h['daysLeft'] >= 0)
                                    <form method="POST" action="{{ route('admin.certificate.restore', $h['id']) }}">@csrf<x-button variant="secondary">Restore</x-button></form>
                                @endif
                            </td>
                        </tr>
                    @endforeach
                </tbody>
            </table>
        </x-card>
    @endif
</x-layouts.app>
