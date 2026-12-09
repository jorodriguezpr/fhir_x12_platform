<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers\Auth;

use App\Http\Controllers\Controller;
use App\Http\Middleware\EnsureSignedIn;
use App\Services\OidcClient;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;
use Throwable;

class LoginController extends Controller
{
    public function __construct(private readonly OidcClient $oidc)
    {
    }

    public function show(): View|RedirectResponse
    {
        if (session()->has('oidc.access_token')) {
            return redirect()->route('dashboard');
        }

        return view('auth.login');
    }

    /** Sends the browser to the authorization server's login page. */
    public function redirect(): RedirectResponse
    {
        try {
            $login = $this->oidc->beginLogin();
        } catch (Throwable $e) {
            return redirect()->route('login')->with('error', $e->getMessage());
        }
        session(['oidc_login' => ['state' => $login['state'], 'verifier' => $login['verifier'], 'nonce' => $login['nonce']]]);

        return redirect()->away($login['url']);
    }

    /** The authorization server sends the browser back here with a one-time code. */
    public function callback(Request $request): RedirectResponse
    {
        $pending = session()->pull('oidc_login');
        if ($request->filled('error')) {
            return redirect()->route('login')->with('error', 'Sign-in was cancelled or refused: '.$request->query('error_description', $request->query('error')));
        }
        if (! $pending || ! hash_equals($pending['state'], (string) $request->query('state'))) {
            return redirect()->route('login')->with('error', 'The sign-in could not be verified. Please try again.');
        }
        try {
            $tokens = $this->oidc->exchangeCode((string) $request->query('code'), $pending['verifier']);
        } catch (Throwable $e) {
            return redirect()->route('login')->with('error', $e->getMessage());
        }
        $idClaims = isset($tokens['id_token']) ? OidcClient::claims($tokens['id_token']) : [];
        if (($idClaims['nonce'] ?? null) !== $pending['nonce']) {
            return redirect()->route('login')->with('error', 'The sign-in could not be verified. Please try again.');
        }

        $request->session()->regenerate();
        EnsureSignedIn::storeTokens($tokens);

        return redirect()->intended(route('dashboard'));
    }

    public function logout(Request $request): RedirectResponse
    {
        $idToken = session('oidc.id_token');
        $request->session()->invalidate();
        $request->session()->regenerateToken();

        try {
            $url = $this->oidc->logoutUrl($idToken, route('login'));
        } catch (Throwable) {
            $url = null;
        }

        return $url ? redirect()->away($url) : redirect()->route('login');
    }
}
