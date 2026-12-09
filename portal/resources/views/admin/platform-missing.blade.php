{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="Platform folder" subtitle="Certificate and settings need the shared platform folder">
    @include('admin.partials.platform-tabs', ['tab' => request()->routeIs('admin.certificate*') ? 'certificate' : 'settings'])
    <x-card title="Set up the platform folder" accent="amber">
        <div class="space-y-3 text-sm text-slate-600 dark:text-slate-300">
            <p>The certificate and the settings are kept in one folder on this server that every app reads. It is not set up yet.</p>
            <ol class="list-inside list-decimal space-y-1">
                <li>Choose a folder only administrators and the service accounts can read, for example <span class="font-mono">C:\FhirPlatform</span>.</li>
                <li>Set it in the portal's <span class="font-mono">.env</span>: <span class="font-mono">PLATFORM_HOME=C:\FhirPlatform</span></li>
                <li>Set the same folder for the FHIR server and the X12 gateway (<span class="font-mono">platform.home</span> in their config/secrets file, or the
                    <span class="font-mono">PLATFORM_HOME</span> environment variable) and for Keycloak (<span class="font-mono">start-keycloak.ps1 -PlatformHome</span>).</li>
                <li>Open this page again. See docs/ADMINISTRATION.md of the FHIR server.</li>
            </ol>
        </div>
    </x-card>
</x-layouts.app>
