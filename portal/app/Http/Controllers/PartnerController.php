<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Http\Controllers;

use App\Platform\KeycloakAdmin;
use App\Platform\PlatformSettings;
use App\Support\PortalUser;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\View\View;
use RuntimeException;

/**
 * Administration → X12 partners: the accounts trading partners use in the WS-Security UsernameToken of the CAQH
 * CORE envelope (Keycloak users with the x12-partner role). Passwords are generated and shown once.
 */
class PartnerController extends Controller
{
    private function admin(): KeycloakAdmin
    {
        return new KeycloakAdmin(PlatformSettings::fromConfig() ?? abort(404, 'The platform folder is not set up (PLATFORM_HOME).'));
    }

    private static function audit(string $action, string $detail): void
    {
        PlatformSettings::fromConfig()?->home()->audit(PortalUser::fromSession()?->username() ?? 'administrator', $action, $detail);
    }

    public function index(): View
    {
        $settings = PlatformSettings::fromConfig();
        if ($settings === null) {
            return view('admin.platform-missing');
        }
        $admin = new KeycloakAdmin($settings);
        $partners = [];
        $error = null;
        if ($admin->configured()) {
            try {
                $partners = $admin->partners();
            } catch (RuntimeException $e) {
                $error = $e->getMessage();
            }
        }

        return view('admin.partners', ['configured' => $admin->configured(), 'partners' => $partners, 'error' => $error,
            'created' => session('partner_password'), 'gateway' => $settings->get('addresses.gateway')]);
    }

    public function store(Request $request): RedirectResponse
    {
        $data = $request->validate([
            'username' => ['required', 'string', 'regex:/^[a-z0-9][a-z0-9._-]{2,59}$/'],
            'name' => ['required', 'string', 'max:120'],
            'email' => ['nullable', 'email', 'max:200'],
        ], ['username.regex' => 'Lower-case letters, digits, dot, dash or underscore (3 to 60).']);
        try {
            $password = $this->admin()->createPartner($data['username'], trim($data['name']), $data['email'] ?? null);
        } catch (RuntimeException $e) {
            return back()->withInput()->withErrors(['username' => $e->getMessage()]);
        }
        self::audit('x12 partner added', "{$data['username']} ({$data['name']})");

        return redirect()->route('admin.partners')->with('partner_password', ['username' => $data['username'], 'password' => $password, 'new' => true]);
    }

    public function resetPassword(string $id, Request $request): RedirectResponse
    {
        try {
            $password = $this->admin()->resetPartnerPassword($id);
        } catch (RuntimeException $e) {
            return back()->withErrors(['partner' => $e->getMessage()]);
        }
        $username = (string) $request->input('username');
        self::audit('x12 partner password reset', $username);

        return redirect()->route('admin.partners')->with('partner_password', ['username' => $username, 'password' => $password, 'new' => false]);
    }

    public function toggle(string $id, Request $request): RedirectResponse
    {
        $enable = $request->boolean('enable');
        try {
            $this->admin()->setPartnerEnabled($id, $enable);
        } catch (RuntimeException $e) {
            return back()->withErrors(['partner' => $e->getMessage()]);
        }
        $username = (string) $request->input('username');
        self::audit($enable ? 'x12 partner enabled' : 'x12 partner disabled', $username);

        return redirect()->route('admin.partners')->with('status', $enable ? "{$username} enabled."
            : "{$username} disabled. The gateway refuses it within 5 minutes (it remembers recent sign-ins that long).");
    }

    public function destroy(string $id, Request $request): RedirectResponse
    {
        try {
            $this->admin()->deletePartner($id);
        } catch (RuntimeException $e) {
            return back()->withErrors(['partner' => $e->getMessage()]);
        }
        $username = (string) $request->input('username');
        self::audit('x12 partner removed', $username);

        return redirect()->route('admin.partners')->with('status', "{$username} removed.");
    }
}
