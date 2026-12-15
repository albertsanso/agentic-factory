# Spec Delta

## Purpose

Brings the agents' work into the team's normal review and CI process.

## ADDED Requirements

### Requirement: Finished work becomes a pull request

The system SHALL open one pull request per work item, with a summary, the checks that ran and a link to the work item.

#### Scenario: Retry

- **WHEN** opening the pull request is repeated after a crash
- **THEN** there is still exactly one pull request

### Requirement: CI results return to the workflow

The system SHALL return failed CI checks to the Coder within the limit for rework rounds.

#### Scenario: Red build

- **WHEN** a required check fails
- **THEN** the Coder receives the failed check and its log

### Requirement: Conflicts are handled

The system SHALL bring a change up to date when the target branch has moved and the change no longer applies.

#### Scenario: Conflict

- **WHEN** the change conflicts with the target branch
- **THEN** an agent resolves it and verification runs again, or the work item is blocked

### Requirement: Authors of commits do not approve

The system SHALL refuse a decision at a gate by a user who authored a commit of the change.

#### Scenario: Own commit

- **WHEN** a user with the required role approves a change that holds a commit of theirs
- **THEN** the decision is refused

### Requirement: Credentials are short-lived

The system SHALL use credentials limited to one repository that expire within an hour, and SHALL keep them out of sandboxes and prompts.

#### Scenario: Push

- **WHEN** a branch is pushed
- **THEN** the credential is used outside the sandbox only
