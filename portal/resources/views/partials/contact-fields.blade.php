{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php
    $contactAddr = \App\Support\FhirForm::address($resource);
@endphp
<x-card title="Contact" :accent="$accent">
    <div class="grid gap-5 md:grid-cols-2">
        <label class="block text-sm">
            <span class="font-medium text-slate-700 dark:text-slate-200">Phone</span>
            <input name="phone" value="{{ old('phone', \App\Support\FhirForm::telecom($resource, 'phone')) }}" maxlength="40" class="field">
        </label>
        <label class="block text-sm">
            <span class="font-medium text-slate-700 dark:text-slate-200">Email</span>
            <input type="email" name="email" value="{{ old('email', \App\Support\FhirForm::telecom($resource, 'email')) }}" maxlength="120" class="field">
        </label>
        <label class="block text-sm md:col-span-2">
            <span class="font-medium text-slate-700 dark:text-slate-200">Street address</span>
            <input name="address_line" value="{{ old('address_line', $contactAddr['line']) }}" maxlength="200" class="field">
        </label>
        <label class="block text-sm">
            <span class="font-medium text-slate-700 dark:text-slate-200">City</span>
            <input name="city" value="{{ old('city', $contactAddr['city']) }}" maxlength="80" class="field">
        </label>
        <div class="grid grid-cols-2 gap-5">
            <label class="block text-sm">
                <span class="font-medium text-slate-700 dark:text-slate-200">State</span>
                <input name="state" value="{{ old('state', $contactAddr['state']) }}" maxlength="40" class="field">
            </label>
            <label class="block text-sm">
                <span class="font-medium text-slate-700 dark:text-slate-200">Postal code</span>
                <input name="postal_code" value="{{ old('postal_code', $contactAddr['postalCode']) }}" maxlength="20" class="field">
            </label>
        </div>
    </div>
</x-card>
