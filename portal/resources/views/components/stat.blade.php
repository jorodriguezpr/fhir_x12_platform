{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@props(['label', 'value', 'color', 'href' => null, 'icon' => null])

@php
    $tints = [
        'brand'   => ['bg-brand-100 text-brand-700 dark:bg-brand-500/15 dark:text-brand-300', '79 140 249'],
        'sky'     => ['bg-sky-100 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300', '14 165 233'],
        'emerald' => ['bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300', '16 185 129'],
        'violet'  => ['bg-violet-100 text-violet-700 dark:bg-violet-500/15 dark:text-violet-300', '139 92 246'],
        'amber'   => ['bg-amber-100 text-amber-700 dark:bg-amber-500/15 dark:text-amber-300', '245 158 11'],
        'rose'    => ['bg-rose-100 text-rose-700 dark:bg-rose-500/15 dark:text-rose-300', '244 63 94'],
        'indigo'  => ['bg-indigo-100 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300', '99 102 241'],
        'slate'   => ['bg-slate-100 text-slate-700 dark:bg-slate-500/15 dark:text-slate-300', '100 116 139'],
    ];
    [$tint, $rgb] = $tints[$color] ?? $tints['slate'];
    $base = 'group relative w-full overflow-hidden rounded-2xl border border-slate-200/70 bg-white p-5 text-left shadow-[var(--shadow-soft)] transition duration-150 dark:border-white/10 dark:bg-slate-900 '
        .($href ? 'hover:-translate-y-0.5 hover:shadow-lg focus:outline-none focus-visible:ring-2 focus-visible:ring-brand-500/40 ' : '');
@endphp
<{{ $href ? 'a' : 'div' }} @if ($href) href="{{ $href }}" @endif
    {{ $attributes->merge(['class' => $base]) }}
    style="--tint-rgb: {{ $rgb }}">
    <span class="pointer-events-none absolute inset-0 bg-tint-glow" aria-hidden="true"></span>
    <div class="relative">
        @if ($icon)
            <span class="grid h-9 w-9 place-items-center rounded-xl {{ $tint }}">
                <svg class="h-4.5 w-4.5" fill="none" stroke="currentColor" stroke-width="1.7" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="{{ $icon }}"/></svg>
            </span>
        @endif
        <div class="mt-2.5 text-xs font-medium tracking-wide text-slate-500 dark:text-slate-400">{{ $label }}</div>
        <div class="mt-0.5 text-3xl font-semibold tabular-nums tracking-tight text-slate-900 dark:text-slate-100">{{ $value }}</div>
    </div>
</{{ $href ? 'a' : 'div' }}>
