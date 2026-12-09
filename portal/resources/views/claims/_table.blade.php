{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
@php use App\Support\Fhir; @endphp
@if (empty($claims))
    <x-empty icon="M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2" color="violet">No claims.</x-empty>
@else
    <div class="overflow-x-auto">
        <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
            <thead class="table-head">
            <tr>
                <th class="px-5 py-2.5">Claim</th>
                <th class="px-5 py-2.5">Patient</th>
                <th class="px-5 py-2.5">Type</th>
                <th class="px-5 py-2.5">Created</th>
                <th class="px-5 py-2.5 text-right">Billed</th>
                <th class="px-5 py-2.5">Adjudication</th>
                <th class="px-5 py-2.5 text-right">Plan pays</th>
            </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 dark:divide-white/5">
            @foreach ($claims as $c)
                @php($resp = $responsesByClaim['Claim/'.$c['id']] ?? null)
                <tr class="transition duration-150 hover:bg-violet-50/50 dark:hover:bg-white/5">
                    <td class="px-5 py-3">
                        <a href="{{ route('claims.show', $c['id']) }}" class="font-medium text-violet-700 hover:underline dark:text-violet-300">
                            {{ Fhir::identifier($c, 'urn:payerdb:claim') ?? ('Claim/'.$c['id']) }}
                        </a>
                        <div class="text-xs text-slate-500 dark:text-slate-400">{{ $c['use'] === 'claim' ? 'Claim' : ucfirst($c['use']) }}</div>
                    </td>
                    <td class="px-5 py-3">{{ Fhir::name($included[$c['patient']['reference'] ?? ''] ?? null) }}</td>
                    <td class="px-5 py-3">{{ Fhir::code($c['type'] ?? null) }}</td>
                    <td class="px-5 py-3 tabular-nums text-slate-500 dark:text-slate-400">{{ Fhir::date($c['created'] ?? null) }}</td>
                    <td class="px-5 py-3 text-right tabular-nums">{{ Fhir::money($c['total'] ?? null) }}</td>
                    <td class="px-5 py-3">
                        @if ($resp)
                            <x-badge :value="$resp['outcome']" />
                        @else
                            <x-badge value="pending">not adjudicated</x-badge>
                        @endif
                    </td>
                    <td class="px-5 py-3 text-right font-medium tabular-nums">
                        {{ $resp ? Fhir::money($resp['payment']['amount'] ?? null) : '—' }}
                    </td>
                </tr>
            @endforeach
            </tbody>
        </table>
    </div>
@endif
