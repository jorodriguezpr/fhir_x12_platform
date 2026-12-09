<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Middleware;

use App\Services\OidcClient;
use App\Support\PortalUser;
use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;
use Throwable;

/**
 * Pages need a signed-in user. Refreshes the access token shortly before it expires;
 * when that fails, the user signs in again.
 *
 * Use as "signed.in" for any signed-in user, "signed.in:staff" for provider/payer staff,
 * "signed.in:manage" for insurance company staff and administrators (add / edit / disable / delete records),
 * "signed.in:admin" for platform administrators.
 */
class EnsureSignedIn
{
    public function __construct(private readonly OidcClient $oidc)
    {
    }

    public function handle(Request $request, Closure $next, ?string $level = null): Response
    {
        if (! session()->has('oidc.access_token')) {
            session(['url.intended' => $request->fullUrl()]);

            return redirect()->route('login');
        }

        if ((int) session('oidc.expires_at', 0) - 30 < time()) {
            try {
                $this->storeTokens($this->oidc->refresh((string) session('oidc.refresh_token')));
            } catch (Throwable) {
                session()->forget(['oidc']);
                session(['url.intended' => $request->fullUrl()]);

                return redirect()->route('login')->with('status', 'Your session has expired. Please sign in again.');
            }
        }

        $user = PortalUser::fromSession();
        if ($level === 'staff' && ! $user->isStaff()) {
            abort(403, 'This page is for provider and payer staff.');
        }
        if ($level === 'manage' && ! $user->canManage()) {
            abort(403, 'This page is for insurance company staff and platform administrators.');
        }
        if ($level === 'admin' && ! $user->isAdmin()) {
            abort(403, 'This page is for platform administrators.');
        }

        return $next($request);
    }

    /** Keeps the tokens of a token-endpoint answer in the session. */
    public static function storeTokens(array $tokens): void
    {
        session([
            'oidc.access_token' => $tokens['access_token'],
            'oidc.refresh_token' => $tokens['refresh_token'] ?? session('oidc.refresh_token'),
            'oidc.id_token' => $tokens['id_token'] ?? session('oidc.id_token'),
            'oidc.expires_at' => time() + (int) ($tokens['expires_in'] ?? 300),
        ]);
    }
}
