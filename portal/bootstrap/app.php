<?php
// Based on the Laravel application skeleton (MIT, Copyright (c) Taylor Otwell).
// Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net; changes under Apache-2.0
// SPDX-License-Identifier: Apache-2.0 AND MIT

use App\Http\Middleware\EnsureSignedIn;
use App\Services\FhirException;
use Illuminate\Foundation\Application;
use Illuminate\Foundation\Configuration\Exceptions;
use Illuminate\Foundation\Configuration\Middleware;
use Illuminate\Http\Request;

return Application::configure(basePath: dirname(__DIR__))
    ->withRouting(
        web: __DIR__.'/../routes/web.php',
        commands: __DIR__.'/../routes/console.php',
        health: '/up',
    )
    ->withMiddleware(function (Middleware $middleware): void {
        $middleware->alias(['signed.in' => EnsureSignedIn::class]);
    })
    ->withExceptions(function (Exceptions $exceptions): void {
        $exceptions->shouldRenderJsonWhen(
            fn (Request $request) => $request->is('api/*') || $request->expectsJson(),
        );

        // The FHIR server refused or failed: show its message instead of a stack trace.
        $exceptions->render(function (FhirException $e, Request $request) {
            if ($e->status === 401) {
                session()->forget('oidc');

                return redirect()->route('login')->with('status', $e->getMessage());
            }

            return response()->view('errors.fhir', ['error' => $e], in_array($e->status, [403, 404], true) ? $e->status : 502);
        });
    })->create();
