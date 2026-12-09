<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace Tests\Feature;

use Illuminate\Support\Facades\Http;
use Tests\TestCase;

/** About: open to everyone, linked from the sign-in page and the menu. */
class AboutPageTest extends TestCase
{
    public function test_about_page_shows_version_developer_and_components(): void
    {
        cache()->forget('about.fhir-metadata');
        Http::fake(['*/metadata*' => Http::response(['resourceType' => 'CapabilityStatement', 'fhirVersion' => '4.0.1',
            'software' => ['name' => 'HAPI FHIR Server', 'version' => '8.8.0']])]);

        $this->get('/about')->assertOk()
            ->assertSee('Jose Rodriguez Arroyo')->assertSee('jrpcone@gmail.com')
            ->assertSee('github.com/jorodriguezpr')->assertSee('microrepair.net')
            ->assertSee('Apache License 2.0')->assertSee(config('platform.version'))
            ->assertSee('HAPI FHIR Server 8.8.0')->assertSee('FHIR 4.0.1')->assertSee('Laravel '.app()->version());
    }

    public function test_about_page_works_without_the_fhir_server(): void
    {
        cache()->forget('about.fhir-metadata');
        Http::fake(['*' => Http::response('down', 503)]);
        $this->get('/about')->assertOk()->assertSee('not reachable');
    }

    public function test_linked_from_sign_in_and_menu(): void
    {
        $this->get('/login')->assertOk()->assertSee(route('about'));
        Http::fake(['*' => Http::response(['resourceType' => 'Bundle', 'total' => 0, 'entry' => []])]);
        $this->signIn()->get('/')->assertOk()->assertSee(route('about'));
    }
}
