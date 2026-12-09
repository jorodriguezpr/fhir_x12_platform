{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<nav class="mb-6 flex flex-wrap gap-2 text-sm" aria-label="Administration">
    @foreach (['overview' => ['admin.index', 'Overview'], 'certificate' => ['admin.certificate', 'Certificate'], 'settings' => ['admin.settings', 'Settings'], 'feeds' => ['admin.feeds.sources', 'Feed sources'], 'partners' => ['admin.partners', 'X12 partners'], 'connections' => ['admin.connections', 'Connections']] as $key => [$route, $label])
        <a href="{{ route($route) }}" @class([
            'rounded-xl px-3.5 py-2 font-medium transition',
            'bg-slate-900 text-white dark:bg-white dark:text-slate-900' => $tab === $key,
            'border border-slate-200 bg-white text-slate-700 hover:bg-slate-100 dark:border-white/10 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800' => $tab !== $key,
        ])>{{ $label }}</a>
    @endforeach
</nav>
