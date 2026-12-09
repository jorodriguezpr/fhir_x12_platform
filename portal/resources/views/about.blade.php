{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php($row = 'flex flex-wrap justify-between gap-x-4 gap-y-0.5 py-2')
<x-layouts.app title="About" subtitle="{{ config('app.name') }}">
    <div class="grid gap-6 lg:grid-cols-3">
        <x-card title="{{ config('app.name') }}" accent="brand" class="lg:col-span-2">
            <p class="text-sm text-slate-600 dark:text-slate-300">A healthcare interoperability platform built on HL7 FHIR R4. Payers, providers and their systems use it to
                check eligibility, submit and follow claims, keep a provider directory and reconcile payments, through the FHIR REST API
                (SMART on FHIR / OAuth 2.0), this portal, and an X12 gateway for 270/271 eligibility and 276/277 claim status (CAQH CORE).</p>
            <dl class="mt-4 divide-y divide-slate-100 text-sm dark:divide-white/10">
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">Version</dt><dd class="font-mono">{{ $version }}</dd></div>
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">License</dt><dd>Apache License 2.0</dd></div>
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">Copyright</dt><dd>© 2026 {{ $developer['name'] }}</dd></div>
            </dl>
        </x-card>

        <x-card title="Developer" accent="emerald">
            <div class="flex items-center gap-3">
                <div class="bg-brand-gradient grid h-12 w-12 shrink-0 place-items-center rounded-full text-base font-semibold text-white">
                    {{ collect(explode(' ', $developer['name']))->map(fn ($p) => mb_substr($p, 0, 1))->take(2)->implode('') }}</div>
                <div class="font-semibold text-slate-900 dark:text-slate-100">{{ $developer['name'] }}</div>
            </div>
            <ul class="mt-4 space-y-2 text-sm">
                <li><span class="text-slate-500 dark:text-slate-400">Email</span><br><a href="mailto:{{ $developer['email'] }}" class="text-brand-700 underline dark:text-brand-300">{{ $developer['email'] }}</a></li>
                <li><span class="text-slate-500 dark:text-slate-400">GitHub</span><br><a href="{{ $developer['github'] }}" target="_blank" rel="noopener" class="text-brand-700 underline dark:text-brand-300">{{ preg_replace('#^https?://#', '', $developer['github']) }}</a></li>
                <li><span class="text-slate-500 dark:text-slate-400">Website</span><br><a href="{{ $developer['website'] }}" target="_blank" rel="noopener" class="text-brand-700 underline dark:text-brand-300">{{ preg_replace('#^https?://#', '', $developer['website']) }}</a></li>
            </ul>
        </x-card>
    </div>

    <div class="mt-6 grid gap-6 lg:grid-cols-2">
        <x-card title="Components" accent="sky">
            <dl class="divide-y divide-slate-100 text-sm dark:divide-white/10">
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">FHIR server</dt>
                    <dd>{{ $fhir['software'] ?? 'not reachable' }}@if ($fhir['fhirVersion'] ?? null) · FHIR {{ $fhir['fhirVersion'] }}@endif</dd></div>
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">Portal</dt><dd>Laravel {{ $laravel }} · PHP {{ $php }}</dd></div>
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">X12 gateway</dt><dd>CAQH CORE Rule 2.2.0 · 005010X279A1 / X212</dd></div>
                <div class="{{ $row }}"><dt class="text-slate-500 dark:text-slate-400">Sign-in</dt><dd>Keycloak · SMART on FHIR</dd></div>
            </dl>
        </x-card>

        <x-card title="Credits" accent="violet">
            <ul class="space-y-2 text-sm text-slate-600 dark:text-slate-300">
                <li><span class="font-medium text-slate-800 dark:text-slate-100">HAPI FHIR</span> and the HAPI FHIR JPA Server Starter, Smile CDR, Inc. and contributors (Apache License 2.0)</li>
                <li><span class="font-medium text-slate-800 dark:text-slate-100">Laravel</span>, Taylor Otwell (MIT License)</li>
                <li><span class="font-medium text-slate-800 dark:text-slate-100">Keycloak</span> (Apache License 2.0), <span class="font-medium text-slate-800 dark:text-slate-100">Spring Boot</span> (Apache License 2.0), <span class="font-medium text-slate-800 dark:text-slate-100">Tailwind CSS</span> (MIT License)</li>
            </ul>
            <p class="mt-4 text-xs text-slate-500 dark:text-slate-400">HL7®, FHIR® and the FHIR flame design are trademarks of Health Level Seven International; their use does not
                constitute endorsement by HL7. ASC X12® and X12® are trademarks of the Accredited Standards Committee X12. CAQH® and CORE® are
                trademarks of CAQH. All sample data is fictitious. The full list of third-party components and their licenses is in the NOTICE file.</p>
        </x-card>
    </div>
</x-layouts.app>
