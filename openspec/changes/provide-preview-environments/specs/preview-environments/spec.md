# Spec Delta

## Purpose

Lets people and agents check a running change before it is merged.

## ADDED Requirements

### Requirement: Changes can be previewed

The system SHALL provide a temporary environment per change for repositories that configure one.

#### Scenario: Pull request updated

- **WHEN** the change is updated
- **THEN** the environment shows the new version at the same address

### Requirement: Previews are temporary

The system SHALL remove an environment when its change is merged or closed, or when its time limit is reached.

#### Scenario: Merge

- **WHEN** the change is merged
- **THEN** the environment and its data are removed

### Requirement: Previews hold no production access

The system SHALL NOT give a preview access to production data or credentials.

#### Scenario: Production database

- **WHEN** the application tries to reach a production database
- **THEN** the connection fails
