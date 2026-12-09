{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@props(['icon' => null, 'color' => null])
@php
    $tint = [
        'brand'   => 'bg-brand-100 text-brand-700 dark:bg-brand-500/15 dark:text-brand-300',
        'sky'     => 'bg-sky-100 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300',
        'emerald' => 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300',
        'violet'  => 'bg-violet-100 text-violet-700 dark:bg-violet-500/15 dark:text-violet-300',
        'amber'   => 'bg-amber-100 text-amber-700 dark:bg-amber-500/15 dark:text-amber-300',
        'rose'    => 'bg-rose-100 text-rose-700 dark:bg-rose-500/15 dark:text-rose-300',
        'indigo'  => 'bg-indigo-100 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300',
        'slate'   => 'bg-slate-100 text-slate-600 dark:bg-slate-500/15 dark:text-slate-300',
    ][$color] ?? 'bg-slate-100 text-slate-500 dark:bg-white/10 dark:text-slate-400';
@endphp
<div {{ $attributes->merge(['class' => 'flex flex-col items-center gap-3 py-10 text-center text-sm text-slate-500 dark:text-slate-400']) }}>
    <span class="grid h-12 w-12 place-items-center rounded-full {{ $tint }}">
        @if ($icon)
            <svg class="h-5.5 w-5.5" fill="none" stroke="currentColor" stroke-width="1.6" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="{{ $icon }}"/></svg>
        @else
            <svg class="h-5.5 w-5.5" fill="none" stroke="currentColor" stroke-width="1.6" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M20 13V7a2 2 0 00-2-2H6a2 2 0 00-2 2v6m16 0v5a2 2 0 01-2 2H6a2 2 0 01-2-2v-5m16 0h-2.6a2 2 0 00-1.6.8l-.9 1.2a2 2 0 01-1.6.8h-3.6a2 2 0 01-1.6-.8l-.9-1.2a2 2 0 00-1.6-.8H4"/></svg>
        @endif
    </span>
    <div>{{ $slot }}</div>
</div>
