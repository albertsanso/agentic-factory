# Spec Delta

## Purpose

Gives stages and people a dependable record of what each run produced.

## ADDED Requirements

### Requirement: Outputs are stored as artifacts

The system SHALL store each output of a run as an immutable artifact with type, version and producing run.

#### Scenario: Second round

- **WHEN** a stage runs a second time for the same work item
- **THEN** a new version is stored and the first stays available

### Requirement: Artifacts follow a schema

The system SHALL validate structured artifacts against the schema of their type before the workflow continues.

#### Scenario: Invalid report

- **WHEN** an agent's report does not follow its schema
- **THEN** the agent gets a limited number of attempts to repair it, and then the work item is blocked

### Requirement: Changes of any encoding are kept

The system SHALL store changes byte for byte, up to a configured size.

#### Scenario: Legacy encoding

- **WHEN** a change contains a file in ISO 8859-1
- **THEN** the next stage receives exactly the same bytes
