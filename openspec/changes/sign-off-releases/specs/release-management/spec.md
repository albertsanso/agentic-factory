# Spec Delta

## Purpose

Ensures that what reaches production was complete, signed off by the right people and can be explained later.

## ADDED Requirements

### Requirement: Releases collect merged work

The system SHALL collect merged work items of a project in a release with a version, and SHALL produce release notes from them.

#### Scenario: Work merged after sign-off started

- **WHEN** a work item is merged while the release waits for its sign-off
- **THEN** it goes into the next release

### Requirement: Incomplete releases are held

The system SHALL open the sign-off of a release only when every acceptance criterion of its work items is covered by a passing test.

#### Scenario: Pending test

- **WHEN** a criterion has a test that does not pass yet
- **THEN** the sign-off does not open, and the criterion is named

### Requirement: Releases need their sign-off

The system SHALL NOT let a release continue before every approver role named in the workflow has signed it.

#### Scenario: One of two signatures

- **WHEN** the release manager has signed and the QA lead has not
- **THEN** the release waits

### Requirement: Audit packs are complete and fixed

The system SHALL produce, where the workflow asks for it, an audit pack with the traceability matrix, approvals, runs with agent versions, and test reports, and SHALL NOT change it after the sign-off.

#### Scenario: Missing link

- **WHEN** a change cannot be traced to a requirement
- **THEN** the pack is not complete, and the change is named

### Requirement: Deployments are recorded

The system SHALL record the environment, version and time of each deployment for the work items in the release.

#### Scenario: Release deployed

- **WHEN** a release reaches production
- **THEN** its work items show as deployed, with that version
