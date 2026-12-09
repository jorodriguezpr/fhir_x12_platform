{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<!DOCTYPE html>
<html lang="{{ str_replace('_', '-', app()->getLocale()) }}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Sign in · {{ config('app.name') }}</title>
    <script>try{const t=localStorage.getItem('theme');if(t==='dark'||(!t&&matchMedia('(prefers-color-scheme: dark)').matches))document.documentElement.classList.add('dark')}catch(e){}</script>
    @fonts
    @vite(['resources/css/app.css', 'resources/js/app.js'])
</head>
<body class="min-h-screen bg-slate-950 text-slate-800 antialiased">
<div class="grid min-h-screen md:grid-cols-2">
    {{-- Left: brand gradient panel (desktop only) --}}
    <div class="relative hidden overflow-hidden bg-brand-gradient md:block">
        <div class="absolute inset-0 opacity-40" aria-hidden="true"
             style="background-image: radial-gradient(60% 50% at 20% 15%, rgb(255 255 255 / 0.35), transparent 60%), radial-gradient(50% 45% at 85% 80%, rgb(255 255 255 / 0.25), transparent 60%), radial-gradient(30% 30% at 70% 25%, rgb(255 255 255 / 0.2), transparent 60%)"></div>
        <div class="relative flex h-full flex-col justify-between p-12 text-white">
            <div class="flex items-center gap-3">
                <div class="grid h-11 w-11 place-items-center rounded-2xl bg-white/15 text-xl font-semibold backdrop-blur">F</div>
                <div>
                    <div class="text-lg font-semibold tracking-tight">{{ config('app.name') }}</div>
                    <div class="text-sm text-white/70">HL7 FHIR R4 · SMART</div>
                </div>
            </div>
            <div>
                <h1 class="max-w-md text-3xl font-semibold leading-snug tracking-tight">Healthcare interoperability, without the paperwork.</h1>
                <p class="mt-3 max-w-md text-white/80">Check eligibility, submit claims, reconcile payments and look up providers — on live HL7 FHIR R4.</p>
            </div>
            <p class="text-xs text-white/60">Secured with SMART on FHIR (OAuth 2.0 / OpenID Connect)</p>
        </div>
    </div>

    {{-- Right: sign-in card --}}
    <div class="grid place-items-center bg-slate-50 px-4 py-12 dark:bg-slate-950">
        <div class="w-full max-w-md rounded-2xl border border-slate-200/70 bg-white p-8 shadow-[var(--shadow-soft)] dark:border-white/10 dark:bg-slate-900">
            <div class="flex items-center gap-3">
                <div class="grid h-10 w-10 place-items-center rounded-xl bg-brand-gradient text-lg font-semibold text-white md:hidden">F</div>
                <div>
                    <h1 class="text-lg font-semibold tracking-tight text-slate-900 dark:text-slate-100">{{ config('app.name') }}</h1>
                    <p class="text-sm text-slate-500 dark:text-slate-400">Healthcare interoperability on HL7 FHIR R4</p>
                </div>
            </div>
            <p class="mt-6 text-sm text-slate-600 dark:text-slate-300">Check insurance eligibility, submit and follow claims, validate payments from medical plans, and look up providers.</p>
            @if (session('error'))
                <div class="mt-5 flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800 dark:border-rose-500/20 dark:bg-rose-500/10 dark:text-rose-300">
                    <svg class="mt-0.5 h-4.5 w-4.5 shrink-0" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 9v4m0 4h.01M10.3 3.9L1.8 18a2 2 0 001.7 3h17a2 2 0 001.7-3L13.7 3.9a2 2 0 00-3.4 0z"/></svg>
                    <div>{{ session('error') }}</div>
                </div>
            @endif
            @if (session('status'))
                <div class="mt-5 flex items-start gap-2.5 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 dark:border-amber-500/20 dark:bg-amber-500/10 dark:text-amber-300">
                    <svg class="mt-0.5 h-4.5 w-4.5 shrink-0" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 8v4m0 4h.01M10.3 3.9L1.8 18a2 2 0 001.7 3h17a2 2 0 001.7-3L13.7 3.9a2 2 0 00-3.4 0z"/></svg>
                    <div>{{ session('status') }}</div>
                </div>
            @endif
            <form method="POST" action="{{ route('login.redirect') }}" class="mt-6">
                @csrf
                <button class="bg-brand-gradient w-full rounded-xl px-4 py-2.5 text-sm font-semibold text-white shadow-sm transition duration-150 hover:brightness-110 focus:outline-none focus-visible:ring-2 focus-visible:ring-brand-500/40 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900">Sign in</button>
            </form>
            <p class="mt-4 text-center text-xs text-slate-400 dark:text-slate-500">Secured with SMART on FHIR (OAuth 2.0 / OpenID Connect) · <a href="{{ route('about') }}" class="underline hover:text-slate-600 dark:hover:text-slate-300">About</a></p>
        </div>
    </div>
</div>
</body>
</html>
