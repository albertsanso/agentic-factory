# Spec Delta

## Purpose

Prevents credentials and personal data from reaching model providers.

## ADDED Requirements

### Requirement: Secrets are not sent to models

The system SHALL replace detected secrets in prompts, tool results and earlier turns before a request leaves the factory.

#### Scenario: Key in a file

- **WHEN** an agent reads a file that contains an access key
- **THEN** the provider receives a placeholder instead of the key

### Requirement: Redaction is stable

The system SHALL use the same placeholder for the same value within a run.

#### Scenario: Value seen twice

- **WHEN** the same secret occurs in two turns of a run
- **THEN** both turns contain the same placeholder, and earlier turns are sent unchanged

### Requirement: Redactions are recorded

The system SHALL record the kind and place of each redaction, and SHALL NOT record the value.

#### Scenario: Audit

- **WHEN** a secret is redacted
- **THEN** a record names the run and the kind of secret only
