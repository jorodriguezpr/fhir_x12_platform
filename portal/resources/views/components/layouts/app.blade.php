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
    <title>{{ isset($title) ? $title.' · ' : '' }}{{ config('app.name') }}</title>
    <script>try{const t=localStorage.getItem('theme');if(t==='dark'||(!t&&matchMedia('(prefers-color-scheme: dark)').matches))document.documentElement.classList.add('dark')}catch(e){}</script>
    @fonts
    @vite(['resources/css/app.css', 'resources/js/app.js'])
</head>
@php
    $nav = [];
    if ($portalUser?->isStaff()) {
        $nav = [
            ['dashboard', 'Dashboard', 'M3 12l9-9 9 9M5 10v10h14V10', 'brand'],
            ['patients.index', 'Patients', 'M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z', 'sky'],
            ['eligibility.index', 'Eligibility', 'M9 12l2 2 4-4m5.6-4.8A11.9 11.9 0 0112 3a11.9 11.9 0 01-8.6 3.2A12 12 0 0012 21a12 12 0 008.6-14.8z', 'emerald'],
            ['claims.index', 'Claims', 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2', 'violet'],
            ['payments.index', 'Payments', 'M17 9V7a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2m2 4h10a2 2 0 002-2v-6a2 2 0 00-2-2H9a2 2 0 00-2 2v6a2 2 0 002 2zm7-5a2 2 0 11-4 0 2 2 0 014 0z', 'amber'],
            ['directory.providers', 'Providers', 'M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5', 'rose'],
            ['directory.organizations', 'Organizations', 'M3 21h18M5 21V7l7-4 7 4v14M9 21v-4h6v4', 'indigo'],
        ];
        if ($portalUser->isAdmin()) {
            $nav[] = ['admin.index', 'Administration', 'M10.3 4.3c.4-1.8 2.9-1.8 3.4 0a1.7 1.7 0 002.6 1.1c1.5-1 3.3.8 2.3 2.4a1.7 1.7 0 001 2.5c1.8.4 1.8 2.9 0 3.4a1.7 1.7 0 00-1 2.5c1 1.6-.8 3.4-2.3 2.4a1.7 1.7 0 00-2.6 1c-.5 1.8-3 1.8-3.4 0a1.7 1.7 0 00-2.6-1c-1.5 1-3.3-.8-2.4-2.4a1.7 1.7 0 00-1-2.5c-1.8-.5-1.8-3 0-3.4a1.7 1.7 0 001-2.5c-.9-1.6.9-3.4 2.4-2.4 1 .6 2.3.1 2.6-1.1zM15 12a3 3 0 11-6 0 3 3 0 016 0z', 'slate'];
        }
    } elseif ($portalUser?->isPatient()) {
        $nav = [['dashboard', 'My coverage & claims', 'M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z', 'brand']];
    }

    // Section colors as full class strings — Tailwind 4 only sees fully written classes.
    $tintIcon = [
        'brand'   => 'bg-brand-100 text-brand-700 dark:bg-brand-500/15 dark:text-brand-300',
        'sky'     => 'bg-sky-100 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300',
        'emerald' => 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300',
        'violet'  => 'bg-violet-100 text-violet-700 dark:bg-violet-500/15 dark:text-violet-300',
        'amber'   => 'bg-amber-100 text-amber-700 dark:bg-amber-500/15 dark:text-amber-300',
        'rose'    => 'bg-rose-100 text-rose-700 dark:bg-rose-500/15 dark:text-rose-300',
        'indigo'  => 'bg-indigo-100 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300',
        'slate'   => 'bg-slate-200 text-slate-700 dark:bg-slate-500/15 dark:text-slate-300',
    ];
    $tintBar = [
        'brand'   => 'bg-brand-400', 'sky' => 'bg-sky-400', 'emerald' => 'bg-emerald-400', 'violet' => 'bg-violet-400',
        'amber' => 'bg-amber-400', 'rose' => 'bg-rose-400', 'indigo' => 'bg-indigo-400', 'slate' => 'bg-slate-400',
    ];
    $roleLabel = $portalUser?->isAdmin() ? 'Administrator'
        : ($portalUser?->isInsurer() ? 'Insurance company staff'
        : ($portalUser?->isStaff() ? 'Provider / payer staff'
        : ($portalUser?->isPatient() ? 'Patient' : 'No platform role')));
    $initials = collect(explode(' ', trim($portalUser?->name() ?? '')))
        ->filter()->take(2)->map(fn ($w) => mb_strtoupper(mb_substr($w, 0, 1)))->implode('');
@endphp
<body class="min-h-screen bg-slate-50 bg-linear-to-b from-brand-50/60 via-slate-50 to-slate-50 text-slate-800 antialiased dark:bg-slate-950 dark:from-slate-950 dark:via-slate-950 dark:to-slate-950 dark:text-slate-200">
<div class="flex min-h-screen">
    {{-- Desktop sidebar --}}
    <aside class="relative hidden w-64 shrink-0 flex-col bg-slate-950 text-slate-300 md:flex">
        <div class="pointer-events-none absolute inset-x-0 top-0 h-40 bg-brand-gradient opacity-20" aria-hidden="true"></div>
        <div class="relative flex items-center gap-3 px-6 py-5">
            <div class="grid h-9 w-9 place-items-center rounded-xl bg-brand-gradient text-base font-semibold text-white shadow-sm">F</div>
            <div>
                <div class="text-sm font-semibold tracking-tight text-white">{{ config('app.name') }}</div>
                <div class="text-xs text-slate-400">HL7 FHIR R4 · SMART</div>
            </div>
        </div>
        <nav class="relative flex-1 space-y-1 px-3">
            @foreach ($nav as [$route, $label, $icon, $color])
                @php($active = request()->routeIs(str_replace('.index', '', $route).'*') || request()->routeIs($route))
                <a href="{{ route($route) }}"
                   class="group relative flex items-center gap-3 rounded-xl px-3 py-2 text-sm transition duration-150 {{ $active ? 'bg-white/10 text-white' : 'hover:bg-white/5 hover:text-white' }}">
                    <span class="absolute left-0 top-1/2 h-7 w-[3px] -translate-y-1/2 rounded-r-full {{ $active ? 'bg-brand-gradient' : 'bg-transparent' }}" aria-hidden="true"></span>
                    <span class="grid h-8 w-8 shrink-0 place-items-center rounded-lg {{ $tintIcon[$color] }}">
                        <svg class="h-4.5 w-4.5" fill="none" stroke="currentColor" stroke-width="1.6" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="{{ $icon }}"/></svg>
                    </span>
                    {{ $label }}
                </a>
            @endforeach
        </nav>
        @if ($portalUser)
            <div class="relative border-t border-white/10 px-4 py-4 text-sm">
                <div class="flex items-center gap-3">
                    <div class="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-brand-gradient text-xs font-semibold text-white">{{ $initials }}</div>
                    <div class="min-w-0">
                        <div class="truncate font-medium text-white">{{ $portalUser->name() }}</div>
                        <div class="truncate text-xs text-slate-400">{{ $roleLabel }}</div>
                    </div>
                </div>
                <form method="POST" action="{{ route('logout') }}" class="mt-3">
                    @csrf
                    <button class="text-xs text-brand-300 transition hover:text-brand-200">Sign out</button>
                    <span class="mx-1.5 text-xs text-slate-600" aria-hidden="true">·</span><a href="{{ route('about') }}" class="text-xs text-slate-400 transition hover:text-slate-200">About</a>
                </form>
            </div>
        @endif
    </aside>

    <main class="min-w-0 flex-1">
        {{-- Mobile top bar --}}
        <div class="sticky top-0 z-30 flex items-center justify-between border-b border-slate-200/70 bg-white/70 px-4 py-3 backdrop-blur-md md:hidden dark:border-white/10 dark:bg-slate-950/60">
            <div class="flex items-center gap-3">
                <div class="grid h-8 w-8 place-items-center rounded-lg bg-brand-gradient text-sm font-semibold text-white">F</div>
                <span class="text-sm font-semibold tracking-tight">{{ config('app.name') }}</span>
            </div>
            <button id="menu-toggle" type="button" aria-controls="mobile-drawer" aria-expanded="false"
                    class="grid h-9 w-9 place-items-center rounded-xl border border-slate-200 bg-white text-slate-600 transition hover:bg-slate-100 focus:outline-none focus-visible:ring-2 focus-visible:ring-brand-500/40 dark:border-white/10 dark:bg-slate-900 dark:text-slate-300 dark:hover:bg-slate-800">
                <svg class="h-5 w-5" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" d="M4 7h16M4 12h16M4 17h16"/></svg>
                <span class="sr-only">Menu</span>
            </button>
        </div>

        {{-- Mobile drawer --}}
        <div id="mobile-drawer" hidden class="fixed inset-0 z-40 md:hidden">
            <div id="drawer-backdrop" class="absolute inset-0 bg-slate-950/40 backdrop-blur-sm"></div>
            <div id="drawer-panel" class="absolute inset-y-0 left-0 flex w-72 flex-col bg-slate-950 text-slate-300 shadow-xl transition-transform duration-200 -translate-x-full">
                <div class="flex items-center justify-between px-4 py-4">
                    <div class="flex items-center gap-3">
                        <div class="grid h-8 w-8 place-items-center rounded-lg bg-brand-gradient text-sm font-semibold text-white">F</div>
                        <div class="text-sm font-semibold text-white">{{ config('app.name') }}</div>
                    </div>
                    <button id="menu-close" type="button" class="grid h-8 w-8 place-items-center rounded-lg text-slate-400 transition hover:bg-white/5 hover:text-white focus:outline-none focus-visible:ring-2 focus-visible:ring-brand-500/40">
                        <svg class="h-5 w-5" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" d="M6 6l12 12M18 6L6 18"/></svg>
                        <span class="sr-only">Close menu</span>
                    </button>
                </div>
                <nav class="flex-1 space-y-1 px-3">
                    @foreach ($nav as [$route, $label, $icon, $color])
                        @php($active = request()->routeIs(str_replace('.index', '', $route).'*') || request()->routeIs($route))
                        <a href="{{ route($route) }}" data-menu-link
                           class="flex items-center gap-3 rounded-xl px-3 py-2 text-sm transition {{ $active ? 'bg-white/10 text-white' : 'hover:bg-white/5 hover:text-white' }}">
                            <span class="grid h-8 w-8 shrink-0 place-items-center rounded-lg {{ $tintIcon[$color] }}">
                                <svg class="h-4.5 w-4.5" fill="none" stroke="currentColor" stroke-width="1.6" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="{{ $icon }}"/></svg>
                            </span>
                            {{ $label }}
                        </a>
                    @endforeach
                </nav>
                @if ($portalUser)
                    <div class="border-t border-white/10 px-4 py-4 text-sm">
                        <div class="font-medium text-white">{{ $portalUser->name() }}</div>
                        <div class="text-xs text-slate-400">{{ $roleLabel }}</div>
                        <form method="POST" action="{{ route('logout') }}" class="mt-3">
                            @csrf
                            <button class="text-xs text-brand-300 hover:text-brand-200">Sign out</button>
                            <span class="mx-1.5 text-xs text-slate-600" aria-hidden="true">·</span><a href="{{ route('about') }}" class="text-xs text-slate-400 hover:text-slate-200">About</a>
                        </form>
                    </div>
                @endif
            </div>
        </div>

        {{-- Desktop top bar --}}
        <header class="sticky top-0 z-20 hidden items-center justify-between gap-6 border-b border-slate-200/70 bg-white/70 px-6 py-4 backdrop-blur-md md:flex lg:px-10 dark:border-white/10 dark:bg-slate-950/60">
            <div class="min-w-0">
                <div class="h-1 w-10 rounded-full bg-brand-gradient" aria-hidden="true"></div>
                <h1 class="mt-1.5 truncate text-lg font-semibold tracking-tight text-slate-900 dark:text-slate-100">{{ $title ?? '' }}</h1>
                @isset($subtitle)<p class="truncate text-sm text-slate-500 dark:text-slate-400">{{ $subtitle }}</p>@endisset
            </div>
            <div class="flex shrink-0 items-center gap-2">{{ $actions ?? '' }}
                <button id="theme-toggle" type="button"
                        class="ml-1 grid h-9 w-9 place-items-center rounded-xl border border-slate-200 bg-white text-slate-500 transition hover:bg-slate-100 hover:text-slate-800 focus:outline-none focus-visible:ring-2 focus-visible:ring-brand-500/40 dark:border-white/10 dark:bg-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-200">
                    <svg class="hidden h-4.5 w-4.5 dark:block" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M20.4 14.5A8.5 8.5 0 019.5 3.6a8.5 8.5 0 1010.9 10.9z"/></svg>
                    <svg class="h-4.5 w-4.5 dark:hidden" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 3v2m0 14v2m9-9h-2M5 12H3m14.7-6.7l-1.4 1.4M6.7 17.3l-1.4 1.4m0-12.6l1.4 1.4m10.6 10.6l1.4 1.4M15.5 12a3.5 3.5 0 11-7 0 3.5 3.5 0 017 0z"/></svg>
                    <span class="sr-only">Toggle dark mode</span>
                </button>
            </div>
        </header>

        {{-- Mobile header (title only, theme toggle) --}}
        <header class="flex items-center justify-between gap-3 px-4 pt-4 md:hidden">
            <div class="min-w-0">
                <h1 class="truncate text-lg font-semibold tracking-tight text-slate-900 dark:text-slate-100">{{ $title ?? '' }}</h1>
                @isset($subtitle)<p class="truncate text-sm text-slate-500 dark:text-slate-400">{{ $subtitle }}</p>@endisset
            </div>
            <button id="theme-toggle-mobile" type="button"
                    class="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-slate-200 bg-white text-slate-500 transition hover:bg-slate-100 focus:outline-none focus-visible:ring-2 focus-visible:ring-brand-500/40 dark:border-white/10 dark:bg-slate-900 dark:text-slate-400">
                <svg class="hidden h-4.5 w-4.5 dark:block" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M20.4 14.5A8.5 8.5 0 019.5 3.6a8.5 8.5 0 1010.9 10.9z"/></svg>
                <svg class="h-4.5 w-4.5 dark:hidden" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 3v2m0 14v2m9-9h-2M5 12H3m14.7-6.7l-1.4 1.4M6.7 17.3l-1.4 1.4m0-12.6l1.4 1.4m10.6 10.6l1.4 1.4M15.5 12a3.5 3.5 0 11-7 0 3.5 3.5 0 017 0z"/></svg>
                <span class="sr-only">Toggle dark mode</span>
            </button>
        </header>

        <div class="mx-auto w-full max-w-7xl space-y-6 px-4 py-6 sm:px-6 lg:px-10">
            @if (session('status'))
                <div class="flex items-start gap-3 rounded-xl border border-brand-200 bg-brand-50 px-4 py-3 text-sm text-brand-800 dark:border-brand-500/20 dark:bg-brand-500/10 dark:text-brand-300">
                    <svg class="mt-0.5 h-4.5 w-4.5 shrink-0" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z"/></svg>
                    <div>{{ session('status') }}</div>
                </div>
            @endif
            @if ($errors->any())
                <div class="flex items-start gap-3 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800 dark:border-rose-500/20 dark:bg-rose-500/10 dark:text-rose-300">
                    <svg class="mt-0.5 h-4.5 w-4.5 shrink-0" fill="none" stroke="currentColor" stroke-width="1.8" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 9v4m0 4h.01M10.3 3.9L1.8 18a2 2 0 001.7 3h17a2 2 0 001.7-3L13.7 3.9a2 2 0 00-3.4 0z"/></svg>
                    <ul class="list-inside list-disc space-y-0.5">@foreach ($errors->all() as $e)<li>{{ $e }}</li>@endforeach</ul>
                </div>
            @endif
            {{ $slot }}
        </div>
    </main>
</div>
</body>
</html>
