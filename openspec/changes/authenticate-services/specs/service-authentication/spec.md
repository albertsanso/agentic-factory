# Spec Delta

## Purpose

Ensures that only known callers reach each process, so that the factory can run outside a single machine.

## ADDED Requirements

### Requirement: Internal calls are authenticated

Each process SHALL reject calls from callers that it cannot identify.

#### Scenario: Unknown caller

- **WHEN** a request without a valid identity reaches any internal endpoint
- **THEN** it is refused and has no effect

### Requirement: Identities have least privilege

The system SHALL allow each process only the operations its role needs.

#### Scenario: Worker asks for a sandbox

- **WHEN** an agent worker calls the execution process directly
- **THEN** the call is refused

#### Scenario: Tool gateway claims a run

- **WHEN** the tool gateway tries to claim a run
- **THEN** the call is refused

### Requirement: Requesters are authenticated

The system SHALL take the requester of an intent from the authenticated identity, not from the request body.

#### Scenario: Forged requester

- **WHEN** an authenticated user submits an intent in another person's name
- **THEN** the intent is recorded under the user's own identity
