{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="Something went wrong">
    <x-card accent="rose" class="mx-auto max-w-2xl">
        <div class="flex items-start gap-4">
            <span class="grid h-12 w-12 shrink-0 place-items-center rounded-full bg-rose-100 text-rose-700 dark:bg-rose-500/15 dark:text-rose-300">
                <svg class="h-6 w-6" fill="none" stroke="currentColor" stroke-width="1.6" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 9v4m0 4h.01M10.3 3.9L1.8 18a2 2 0 001.7 3h17a2 2 0 001.7-3L13.7 3.9a2 2 0 00-3.4 0z"/></svg>
            </span>
            <div class="min-w-0">
                <p class="text-sm font-medium text-slate-900 dark:text-slate-100">The FHIR server reported a problem:</p>
                <p class="mt-2 rounded-xl bg-rose-50 px-4 py-3 text-sm text-rose-800 dark:bg-rose-500/10 dark:text-rose-200">{{ $error->getMessage() }}</p>
                @if (count($error->issues) > 1)
                    <ul class="mt-3 list-inside list-disc space-y-0.5 text-sm text-slate-500 dark:text-slate-400">@foreach ($error->issues as $i)<li>{{ $i }}</li>@endforeach</ul>
                @endif
                <div class="mt-4"><x-button variant="secondary" href="{{ url()->previous() }}">Back</x-button></div>
            </div>
        </div>
    </x-card>
</x-layouts.app>
