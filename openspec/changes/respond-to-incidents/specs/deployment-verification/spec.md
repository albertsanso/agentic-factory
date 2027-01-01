# Spec Delta

## Purpose

Detects changes that cause harm in production soon after they arrive there.

## ADDED Requirements

### Requirement: Deployments are verified

The system SHALL compare the telemetry after each deployment to production of a repository that names its signals with the time before, without a model, and SHALL show both values of each signal.

#### Scenario: Error rate rises

- **WHEN** the error rate rises by more than the repository allows after a deployment
- **THEN** the check reports a regression and an incident is opened

#### Scenario: Nothing changes

- **WHEN** every signal stays within its limit
- **THEN** the check passes and nobody is disturbed

#### Scenario: Old deployment

- **WHEN** the factory learns of a deployment that is more than a day old
- **THEN** it is recorded and not checked

#### Scenario: Repository without signals

- **WHEN** a repository names no signals
- **THEN** its deployments are recorded and not checked

### Requirement: Missing telemetry is not a success

The system SHALL report a check as unknown, never as passed, when it cannot compare.

#### Scenario: Server unreachable

- **WHEN** the telemetry cannot be read for an hour after the check was due
- **THEN** the check is unknown, with the reason

#### Scenario: Too few samples

- **WHEN** less than half of the expected samples exist on either side
- **THEN** the check is unknown

### Requirement: Overlapping deployments are not blamed

The system SHALL NOT judge a deployment whose window holds a later deployment of the same repository.

#### Scenario: Two deployments close together

- **WHEN** a second deployment follows within the window of the first
- **THEN** the first check is superseded and only the second is judged
