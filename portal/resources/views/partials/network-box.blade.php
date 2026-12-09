{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
{{--
    Network entries (PractitionerRole / OrganizationAffiliation) of one provider, or of one insurer.
    $networks: list of ['entry' => resource, 'other' => resource on the other side]; $otherLabel: column title;
    $provider: ['type' => 'Practitioner'|'Organization', 'id' => ...] when the signed-in insurer may add it.
--}}
@php
    $myEntry = null;
    foreach ($networks as $n) {
        if (($n['entry']['organization']['reference'] ?? null) === $mine) { $myEntry = $n['entry']; }
    }
@endphp
<x-card :title="$title" :accent="$accent" :padding="false">
    @if (($provider ?? null) && $mine && ! $myEntry && $portalUser?->canManage())
        <x-slot:actions>
            <form method="POST" action="{{ route('network.add') }}">
                @csrf
                <input type="hidden" name="type" value="{{ $provider['type'] }}">
                <input type="hidden" name="id" value="{{ $provider['id'] }}">
                <x-button>Add to my network</x-button>
            </form>
        </x-slot:actions>
    @endif
    @if (empty($networks))
        <x-empty :color="$accent">{{ $empty }}</x-empty>
    @else
        <div class="overflow-x-auto">
            <table class="min-w-full divide-y divide-slate-100 text-sm dark:divide-white/10">
                <thead class="table-head">
                <tr><th class="px-5 py-2.5">{{ $otherLabel }}</th><th class="px-5 py-2.5">Since</th><th class="px-5 py-2.5">Status</th><th class="px-5 py-2.5"><span class="sr-only">Actions</span></th></tr>
                </thead>
                <tbody class="divide-y divide-slate-100 dark:divide-white/5">
                @foreach ($networks as $n)
                    @php
                        $e = $n['entry'];
                        $on = ($e['active'] ?? true) !== false;
                        $other = $n['other'];
                        $isMine = ($e['organization']['reference'] ?? null) === $mine;
                        $canChange = $portalUser?->isAdmin() || ($isMine && $portalUser?->canManage());
                        $link = $other ? ($other['resourceType'] === 'Practitioner' ? route('directory.provider', $other['id']) : route('directory.organization', $other['id'])) : null;
                    @endphp
                    <tr class="transition duration-150 hover:bg-slate-50/70 dark:hover:bg-white/5">
                        <td class="px-5 py-3">
                            @if ($link)<a class="font-medium hover:underline" href="{{ $link }}">{{ \App\Support\Fhir::name($other) }}</a>@else — @endif
                            @if ($isMine)<span class="ml-2 text-xs text-slate-500 dark:text-slate-400">(your company)</span>@endif
                        </td>
                        <td class="px-5 py-3 text-xs tabular-nums">{{ \App\Support\Fhir::date($e['period']['start'] ?? null) }}</td>
                        <td class="px-5 py-3"><x-badge :value="$on ? 'active' : 'cancelled'">{{ $on ? 'In network' : 'Disabled' }}</x-badge></td>
                        <td class="px-5 py-3">
                            @if ($canChange)
                                <div class="flex justify-end gap-2">
                                    <form method="POST" action="{{ route('records.status', [$e['resourceType'], $e['id']]) }}">
                                        @csrf
                                        <input type="hidden" name="enable" value="{{ $on ? '0' : '1' }}">
                                        <x-button variant="secondary">{{ $on ? 'Disable' : 'Enable' }}</x-button>
                                    </form>
                                    <form method="POST" action="{{ route('records.destroy', [$e['resourceType'], $e['id']]) }}" onsubmit="return confirm('Remove this provider from the network?')">
                                        @csrf
                                        @method('DELETE')
                                        <x-button variant="danger">Remove</x-button>
                                    </form>
                                </div>
                            @endif
                        </td>
                    </tr>
                @endforeach
                </tbody>
            </table>
        </div>
    @endif
</x-card>
