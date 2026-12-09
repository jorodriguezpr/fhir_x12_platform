{{--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
--}}
<x-layouts.app title="X12 partners" subtitle="Accounts trading partners use for the CAQH CORE eligibility and claim status service">
    @include('admin.partials.platform-tabs', ['tab' => 'partners'])

    @unless ($configured)
        <x-card title="Set up once" accent="amber">
            <div class="space-y-2 text-sm text-slate-600 dark:text-slate-300">
                <p>The portal manages partner accounts in Keycloak with its own administration client. Create it once on the server:</p>
                <p class="font-mono text-xs">cd &lt;portal&gt;<br>php artisan platform:keycloak-setup --admin-user=&lt;Keycloak administrator&gt;</p>
                <p class="text-xs text-slate-500 dark:text-slate-400">It asks for the administrator password, which is used once and not stored.</p>
            </div>
        </x-card>
    @else
        @if ($created)
            <div class="mb-6 rounded-xl border border-emerald-200/70 bg-emerald-50 p-4 text-sm text-emerald-900 dark:border-emerald-500/20 dark:bg-emerald-500/10 dark:text-emerald-200">
                <p class="font-medium">{{ $created['new'] ? 'Partner account created.' : 'New password set.' }} Give these to the partner now: the password is not shown again.</p>
                <dl class="mt-2 grid gap-1 font-mono text-xs sm:grid-cols-[8rem_1fr]">
                    <dt>Username</dt><dd>{{ $created['username'] }}</dd>
                    <dt>Password</dt><dd class="select-all">{{ $created['password'] }}</dd>
                    <dt>Endpoint</dt><dd>{{ $gateway }}</dd>
                </dl>
            </div>
        @endif
        @if ($error)
            <div class="mb-6 rounded-xl border border-rose-200/70 bg-rose-50 p-3 text-sm text-rose-800 dark:border-rose-500/20 dark:bg-rose-500/10 dark:text-rose-200">{{ $error }}</div>
        @endif

        <div class="grid gap-6 lg:grid-cols-3">
            <x-card title="Partners" accent="sky" class="lg:col-span-2">
                @if (! $partners)
                    <p class="text-sm text-slate-600 dark:text-slate-300">No partner accounts yet.</p>
                @else
                    <ul class="divide-y divide-slate-100 text-sm dark:divide-white/10">
                        @foreach ($partners as $p)
                            <li class="flex flex-wrap items-center justify-between gap-3 py-2">
                                <div>
                                    <div class="font-mono text-xs font-semibold">{{ $p['username'] }}</div>
                                    <div class="text-slate-600 dark:text-slate-300">{{ $p['name'] }}@if ($p['email']) · {{ $p['email'] }}@endif</div>
                                    <div class="text-xs text-slate-500 dark:text-slate-400">since {{ $p['created'] ?? '—' }}</div>
                                </div>
                                <div class="flex flex-wrap items-center gap-2">
                                    @if ($p['enabled'])<x-badge value="active">enabled</x-badge>@else<x-badge value="draft">disabled</x-badge>@endif
                                    <form method="POST" action="{{ route('admin.partners.password', $p['id']) }}" onsubmit="return confirm('Give {{ $p['username'] }} a new password? The current one stops working at once.')">
                                        @csrf<input type="hidden" name="username" value="{{ $p['username'] }}"><x-button variant="secondary">New password</x-button></form>
                                    <form method="POST" action="{{ route('admin.partners.toggle', $p['id']) }}">
                                        @csrf<input type="hidden" name="username" value="{{ $p['username'] }}"><input type="hidden" name="enable" value="{{ $p['enabled'] ? 0 : 1 }}">
                                        <x-button variant="secondary">{{ $p['enabled'] ? 'Disable' : 'Enable' }}</x-button></form>
                                    <form method="POST" action="{{ route('admin.partners.destroy', $p['id']) }}" onsubmit="return confirm('Remove the partner account {{ $p['username'] }}?')">
                                        @csrf @method('DELETE')<input type="hidden" name="username" value="{{ $p['username'] }}"><x-button variant="danger">Remove</x-button></form>
                                </div>
                            </li>
                        @endforeach
                    </ul>
                @endif
                <p class="mt-3 text-xs text-slate-500 dark:text-slate-400">The gateway remembers a partner's recent sign-in for up to 5 minutes: a disabled account or a new password takes effect within that time.</p>
            </x-card>

            <x-card title="Add a partner" accent="emerald">
                <form method="POST" action="{{ route('admin.partners.store') }}" class="space-y-4">
                    @csrf
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Username</span>
                        <input name="username" value="{{ old('username') }}" required class="field font-mono text-xs" placeholder="clearinghouse-a" autocomplete="off"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Organization</span>
                        <input name="name" value="{{ old('name') }}" required class="field"></label>
                    <label class="block text-sm"><span class="font-medium text-slate-700 dark:text-slate-200">Contact email</span>
                        <input name="email" type="email" value="{{ old('email') }}" class="field"></label>
                    <p class="text-xs text-slate-500 dark:text-slate-400">A strong password is generated and shown once.</p>
                    <x-button>Create the account</x-button>
                </form>
            </x-card>
        </div>
    @endunless
</x-layouts.app>
