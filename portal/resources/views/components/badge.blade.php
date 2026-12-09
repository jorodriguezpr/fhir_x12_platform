{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@props(['value'])
<span {{ $attributes->merge(['class' => 'inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-medium ring-1 ring-inset '.\App\Support\Fhir::badge($value)]) }}>
    <span class="size-1.5 rounded-full bg-current" aria-hidden="true"></span>{{ $slot->isEmpty() ? $value : $slot }}
</span>
