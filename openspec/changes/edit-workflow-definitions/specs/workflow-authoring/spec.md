# Spec Delta

## Purpose

Lets teams change their delivery process safely, with the effect known before it applies to real work.

## ADDED Requirements

### Requirement: Changes start as a draft

The system SHALL keep edits to a workflow in a draft that no work item uses, and SHALL show that unpublished changes exist.

#### Scenario: Work starts while a draft exists

- **WHEN** a work item starts while a draft has unpublished changes
- **THEN** it uses the published version

### Requirement: Stages can be edited

The system SHALL let an authorised person change the agents, required outputs, exit criteria and gate of each stage, and SHALL show the resulting definition as text.

#### Scenario: Gate made stricter

- **WHEN** a person requires a signature at a gate
- **THEN** the draft and its text show the signature requirement

### Requirement: Mandatory gates are locked

The editor SHALL mark gates that the risk class of the project requires, and SHALL allow only stricter settings for them.

#### Scenario: Removing the merge gate

- **WHEN** a person tries to remove the merge gate of a project with risk class High
- **THEN** the gate stays, and the reason names the risk class

### Requirement: Drafts are checked before publishing

The system SHALL publish a draft only if its schema is valid, all mandatory gates are present and a replay of sample work items completed without a policy violation.

#### Scenario: Replay fails

- **WHEN** a sample work item does not complete with the draft
- **THEN** the draft cannot be published, and the work item and stage are named

#### Scenario: Draft edited after the replay

- **WHEN** a draft changes after its replay
- **THEN** the earlier result no longer counts

#### Scenario: Higher cost

- **WHEN** the replay costs more per work item than the published version
- **THEN** the difference is shown, and publishing stays possible

### Requirement: Publishing creates a version

The system SHALL publish a draft directly as a new, unchangeable version, and use it for new work items and the next iteration without a restart.

#### Scenario: Running work

- **WHEN** a version is published while work items run
- **THEN** they finish with the version they started with

#### Scenario: Version number taken

- **WHEN** a version with the same number was published before or came from a configuration file
- **THEN** publishing is refused, and the existing version stays unchanged

### Requirement: Only authorised people publish

The system SHALL accept the publication of a workflow only from a person who is authorised for it, and never from an agent.

#### Scenario: Agent tries to publish

- **WHEN** a request to publish carries the identity of a run or an agent worker
- **THEN** it is refused and recorded

### Requirement: Publications are recorded

The system SHALL show the difference to the published version before a draft is published, and SHALL record who published it, when, and that difference.

#### Scenario: Process changed

- **WHEN** someone asks later why a gate disappeared
- **THEN** the record names the version, the person, the time and the removed gate
