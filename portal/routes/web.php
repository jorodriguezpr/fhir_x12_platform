<?php
// Based on the Laravel application skeleton (MIT, Copyright (c) Taylor Otwell).
// Modified 2026 by Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net; changes under Apache-2.0
// SPDX-License-Identifier: Apache-2.0 AND MIT

use App\Http\Controllers\AboutController;
use App\Http\Controllers\AdminController;
use App\Http\Controllers\ConnectionController;
use App\Http\Controllers\FeedSourceController;
use App\Http\Controllers\PartnerController;
use App\Http\Controllers\PlatformController;
use App\Http\Controllers\Auth\LoginController;
use App\Http\Controllers\ClaimController;
use App\Http\Controllers\CoverageController;
use App\Http\Controllers\DashboardController;
use App\Http\Controllers\DirectoryController;
use App\Http\Controllers\EligibilityController;
use App\Http\Controllers\PatientController;
use App\Http\Controllers\PaymentController;
use App\Http\Controllers\RecordController;
use App\Services\RecordManager;
use Illuminate\Support\Facades\Route;

// FHIR logical ids and the resource types the record actions accept
Route::pattern('id', '[A-Za-z0-9\-.]{1,64}');
Route::pattern('type', implode('|', RecordManager::TYPES));

// Sign-in (OpenID Connect / SMART on FHIR, authorization code + PKCE)
Route::get('/login', [LoginController::class, 'show'])->name('login');
Route::post('/login', [LoginController::class, 'redirect'])->name('login.redirect');
Route::get('/auth/callback', [LoginController::class, 'callback'])->name('login.callback');
Route::post('/logout', [LoginController::class, 'logout'])->name('logout');
Route::get('/about', AboutController::class)->name('about');

// Any signed-in user (patients see only their own records; the FHIR server enforces it too)
Route::middleware('signed.in')->group(function () {
    Route::get('/', DashboardController::class)->name('dashboard');
    Route::get('/patients/{id}', [PatientController::class, 'show'])->name('patients.show');
    Route::get('/claims/{id}', [ClaimController::class, 'show'])->name('claims.show');
});

// Provider and payer staff
Route::middleware('signed.in:staff')->group(function () {
    Route::get('/patients', [PatientController::class, 'index'])->name('patients.index');

    Route::get('/eligibility', [EligibilityController::class, 'index'])->name('eligibility.index');
    Route::get('/eligibility/new', [EligibilityController::class, 'create'])->name('eligibility.create');
    Route::post('/eligibility', [EligibilityController::class, 'store'])->name('eligibility.store');
    Route::get('/eligibility/{id}', [EligibilityController::class, 'show'])->name('eligibility.show');

    Route::get('/claims', [ClaimController::class, 'index'])->name('claims.index');
    Route::get('/claims-new', [ClaimController::class, 'create'])->name('claims.create');
    Route::post('/claims', [ClaimController::class, 'store'])->name('claims.store');

    Route::get('/payments', [PaymentController::class, 'index'])->name('payments.index');
    Route::get('/payments/new', [PaymentController::class, 'create'])->name('payments.create');
    Route::post('/payments', [PaymentController::class, 'store'])->name('payments.store');
    Route::get('/payments/{id}', [PaymentController::class, 'show'])->name('payments.show');

    Route::get('/providers', [DirectoryController::class, 'providers'])->name('directory.providers');
    Route::get('/providers/{id}', [DirectoryController::class, 'provider'])->name('directory.provider');
    Route::get('/organizations', [DirectoryController::class, 'organizations'])->name('directory.organizations');
    Route::get('/organizations/{id}', [DirectoryController::class, 'organization'])->name('directory.organization');
});

// Insurance company staff and administrators: add, edit, enable/disable and delete records; provider networks
Route::middleware('signed.in:manage')->group(function () {
    Route::get('/patients-new', [PatientController::class, 'create'])->name('patients.create');
    Route::post('/patients', [PatientController::class, 'store'])->name('patients.store');
    Route::get('/patients/{id}/edit', [PatientController::class, 'edit'])->name('patients.edit');
    Route::put('/patients/{id}', [PatientController::class, 'update'])->name('patients.update');

    Route::get('/coverages-new', [CoverageController::class, 'create'])->name('coverages.create');
    Route::post('/coverages', [CoverageController::class, 'store'])->name('coverages.store');
    Route::get('/coverages/{id}/edit', [CoverageController::class, 'edit'])->name('coverages.edit');
    Route::put('/coverages/{id}', [CoverageController::class, 'update'])->name('coverages.update');

    Route::get('/providers-new', [DirectoryController::class, 'createProvider'])->name('directory.providers.create');
    Route::post('/providers', [DirectoryController::class, 'storeProvider'])->name('directory.providers.store');
    Route::get('/providers/{id}/edit', [DirectoryController::class, 'editProvider'])->name('directory.providers.edit');
    Route::put('/providers/{id}', [DirectoryController::class, 'updateProvider'])->name('directory.providers.update');

    Route::get('/organizations-new', [DirectoryController::class, 'createOrganization'])->name('directory.organizations.create');
    Route::post('/organizations', [DirectoryController::class, 'storeOrganization'])->name('directory.organizations.store');
    Route::get('/organizations/{id}/edit', [DirectoryController::class, 'editOrganization'])->name('directory.organizations.edit');
    Route::put('/organizations/{id}', [DirectoryController::class, 'updateOrganization'])->name('directory.organizations.update');

    Route::post('/network', [RecordController::class, 'addToNetwork'])->name('network.add');
    Route::post('/records/{type}/{id}/status', [RecordController::class, 'status'])->name('records.status');
    Route::delete('/records/{type}/{id}', [RecordController::class, 'destroy'])->name('records.destroy');
});

// Platform administrators
Route::middleware('signed.in:admin')->group(function () {
    Route::get('/admin', [AdminController::class, 'index'])->name('admin.index');
    Route::post('/admin/import', [AdminController::class, 'import'])->name('admin.import');
    Route::post('/admin/feeds/{source}/run', [AdminController::class, 'runFeed'])->name('admin.feeds.run')->where('source', '[a-z0-9-]+');
    Route::post('/admin/feeds/{source}/schedule', [AdminController::class, 'scheduleFeed'])->name('admin.feeds.schedule')->where('source', '[a-z0-9-]+');
    Route::get('/admin/certificate', [PlatformController::class, 'certificate'])->name('admin.certificate');
    Route::post('/admin/certificate', [PlatformController::class, 'upload'])->name('admin.certificate.upload');
    Route::post('/admin/certificate/self-signed', [PlatformController::class, 'selfSigned'])->name('admin.certificate.self-signed');
    Route::post('/admin/certificate/restore/{id}', [PlatformController::class, 'restore'])->name('admin.certificate.restore')->where('id', '[0-9-]+');
    Route::get('/admin/settings', [PlatformController::class, 'settingsPage'])->name('admin.settings');
    Route::post('/admin/settings', [PlatformController::class, 'saveSettings'])->name('admin.settings.save');
    Route::get('/admin/feed-sources', [FeedSourceController::class, 'index'])->name('admin.feeds.sources');
    Route::get('/admin/feed-sources/new', [FeedSourceController::class, 'create'])->name('admin.feeds.sources.create');
    Route::post('/admin/feed-sources', [FeedSourceController::class, 'store'])->name('admin.feeds.sources.store');
    Route::post('/admin/feed-sources/take-over', [FeedSourceController::class, 'takeOver'])->name('admin.feeds.sources.take-over');
    Route::get('/admin/feed-sources/{name}', [FeedSourceController::class, 'edit'])->name('admin.feeds.sources.edit')->where('name', '[a-z0-9-]+');
    Route::put('/admin/feed-sources/{name}', [FeedSourceController::class, 'update'])->name('admin.feeds.sources.update')->where('name', '[a-z0-9-]+');
    Route::post('/admin/feed-sources/{name}/toggle', [FeedSourceController::class, 'toggle'])->name('admin.feeds.sources.toggle')->where('name', '[a-z0-9-]+');
    Route::post('/admin/feed-sources/{name}/test', [FeedSourceController::class, 'test'])->name('admin.feeds.sources.test')->where('name', '[a-z0-9-]+');
    Route::delete('/admin/feed-sources/{name}', [FeedSourceController::class, 'destroy'])->name('admin.feeds.sources.destroy')->where('name', '[a-z0-9-]+');
    Route::get('/admin/partners', [PartnerController::class, 'index'])->name('admin.partners');
    Route::post('/admin/partners', [PartnerController::class, 'store'])->name('admin.partners.store');
    Route::post('/admin/partners/{id}/password', [PartnerController::class, 'resetPassword'])->name('admin.partners.password')->where('id', '[0-9a-f-]{36}');
    Route::post('/admin/partners/{id}/toggle', [PartnerController::class, 'toggle'])->name('admin.partners.toggle')->where('id', '[0-9a-f-]{36}');
    Route::delete('/admin/partners/{id}', [PartnerController::class, 'destroy'])->name('admin.partners.destroy')->where('id', '[0-9a-f-]{36}');
    Route::get('/admin/connections', [ConnectionController::class, 'index'])->name('admin.connections');
    Route::post('/admin/connections/{which}', [ConnectionController::class, 'saveDatabase'])->name('admin.connections.database')->where('which', 'fhirDatabase|payerDatabase');
    Route::delete('/admin/connections/{which}', [ConnectionController::class, 'removeDatabase'])->name('admin.connections.remove')->where('which', 'fhirDatabase|payerDatabase');
    Route::post('/admin/connections/{which}/test', [ConnectionController::class, 'testDatabase'])->name('admin.connections.test')->where('which', 'fhirDatabase|payerDatabase');
    Route::post('/admin/clients/{client}/rotate', [ConnectionController::class, 'rotate'])->name('admin.connections.rotate')->where('client', '[a-z0-9-]+');
});
