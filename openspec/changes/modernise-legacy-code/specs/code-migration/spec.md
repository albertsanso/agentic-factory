# Spec Delta

## Purpose

Moves legacy code to new technology without changing what it does.

## ADDED Requirements

### Requirement: Behaviour is recorded first

The system SHALL create tests that pass on the old code before it changes that code.

#### Scenario: Step changes behaviour

- **WHEN** such a test fails after a migration step
- **THEN** the step does not continue to a pull request

### Requirement: Migrations proceed in steps

The system SHALL deliver a migration as pull requests that can each be merged and released on their own.

#### Scenario: Migration paused

- **WHEN** a migration is stopped halfway
- **THEN** the main branch builds and works
