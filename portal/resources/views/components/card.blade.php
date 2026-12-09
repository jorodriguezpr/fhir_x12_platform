{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@props(['title' => null, 'padding' => true, 'accent' => null])

@php
    $accentColor = [
        'brand'   => 'bg-brand-500 dark:bg-brand-400',
        'sky'     => 'bg-sky-500 dark:bg-sky-400',
        'emerald' => 'bg-emerald-500 dark:bg-emerald-400',
        'violet'  => 'bg-violet-500 dark:bg-violet-400',
        'amber'   => 'bg-amber-500 dark:bg-amber-400',
        'rose'    => 'bg-rose-500 dark:bg-rose-400',
        'indigo'  => 'bg-indigo-500 dark:bg-indigo-400',
        'slate'   => 'bg-slate-500 dark:bg-slate-400',
    ][$accent] ?? null;
@endphp
<section {{ $attributes->merge(['class' => 'rounded-2xl border border-slate-200/70 bg-white shadow-[var(--shadow-soft)] dark:border-white/10 dark:bg-slate-900']) }}>
    @if ($title || isset($actions))
        <div class="flex items-center justify-between gap-4 border-b border-slate-100 px-5 py-3.5 dark:border-white/10">
            <h2 class="flex items-center gap-2 text-base font-semibold tracking-tight text-slate-900 dark:text-slate-100">
                @if ($accentColor)<span class="h-2 w-2 rounded-full {{ $accentColor }}" aria-hidden="true"></span>@endif
                {{ $title }}
            </h2>
            <div class="flex items-center gap-2">{{ $actions ?? '' }}</div>
        </div>
    @endif
    <div class="{{ $padding ? 'p-5' : '' }}">{{ $slot }}</div>
</section>
