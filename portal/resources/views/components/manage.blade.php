{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
{{-- "Manage" box for a detail page: enabled state, Enable/Disable, Delete (only when nothing uses the record). --}}
@props(['panel', 'accent' => 'slate', 'what' => 'record', 'edit' => null])
@php
    $r = $panel['resource'];
    $enabled = \App\Services\RecordManager::enabled($r);
    $plan = $panel['plan'];
    $type = $r['resourceType'];
    $extra = $plan ? array_slice($plan['delete'], 1) : [];
@endphp
<x-card title="Manage {{ $what }}" :accent="$accent">
    <x-slot:actions>
        <x-badge :value="$enabled ? 'active' : 'cancelled'">{{ $enabled ? 'Enabled' : 'Disabled' }}</x-badge>
    </x-slot:actions>
    @if (! $panel['can'])
        <p class="text-sm text-slate-500 dark:text-slate-400">This {{ $what }} is shared by every insurance company. Only platform administrators, or the insurance company that added it, can change it.</p>
    @else
        <div class="flex flex-wrap items-start gap-3">
            @if ($edit)
                <x-button variant="secondary" href="{{ $edit }}">Edit</x-button>
            @endif
            <form method="POST" action="{{ route('records.status', [$type, $r['id']]) }}">
                @csrf
                <input type="hidden" name="enable" value="{{ $enabled ? '0' : '1' }}">
                <x-button variant="secondary">{{ $enabled ? 'Disable' : 'Enable' }}</x-button>
            </form>
            @if (empty($plan['blockers']))
                <form method="POST" action="{{ route('records.destroy', [$type, $r['id']]) }}"
                      onsubmit="return confirm('Delete this {{ $what }} permanently?{{ $extra ? ' This also deletes '.\App\Services\RecordManager::describe($extra).' that belong to it.' : '' }}')">
                    @csrf
                    @method('DELETE')
                    <x-button variant="danger">Delete</x-button>
                </form>
            @endif
        </div>
        <p class="mt-3 text-xs text-slate-500 dark:text-slate-400">
            Disabling keeps the {{ $what }} and its history{{ in_array($type, ['Coverage', 'Claim', 'PaymentReconciliation', 'CoverageEligibilityResponse'], true) ? ' (FHIR status cancelled)' : ' (FHIR active = false)' }}.
            @if (! empty($plan['blockers']))
                It cannot be deleted: it is used by {{ \App\Services\RecordManager::describe($plan['blockers']) }}.
            @elseif ($extra)
                Deleting also removes {{ \App\Services\RecordManager::describe($extra) }} that belong to it.
            @endif
            @if ($plan['imported'] ?? false)
                It came from the payer database, so the next payer import would add it again if deleted.
            @endif
        </p>
    @endif
</x-card>
