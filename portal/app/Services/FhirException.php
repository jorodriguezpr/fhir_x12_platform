<?php
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0

namespace App\Services;

use Illuminate\Http\Client\Response;
use RuntimeException;

/** An error answer from the FHIR server, with the OperationOutcome's messages when there is one. */
class FhirException extends RuntimeException
{
    public function __construct(string $message, public readonly int $status, public readonly array $issues = [])
    {
        parent::__construct($message, $status);
    }

    public static function fromResponse(Response $response): self
    {
        $body = $response->json();
        $issues = [];
        if (($body['resourceType'] ?? null) === 'OperationOutcome') {
            foreach ($body['issue'] ?? [] as $issue) {
                $issues[] = $issue['diagnostics'] ?? ($issue['details']['text'] ?? ($issue['code'] ?? 'error'));
            }
        }
        $status = $response->status();
        $message = match (true) {
            $status === 401 => 'Your session has expired. Please sign in again.',
            $status === 403 => 'You are not allowed to do this with your current access.',
            $status === 404 => 'Not found.',
            default => $issues ? implode(' ', $issues) : 'The FHIR server answered HTTP '.$status.'.',
        };

        return new self($message, $status, $issues);
    }
}
