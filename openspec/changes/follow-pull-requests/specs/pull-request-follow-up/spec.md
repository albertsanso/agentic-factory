# Spec Delta

## Purpose

Keeps a delivered change moving until people merge or close it.

## ADDED Requirements

### Requirement: CI results return to the workflow

The system SHALL return failed required checks to the Coder within the limit for rework rounds.

#### Scenario: Red build

- **WHEN** a required check of the pull request fails
- **THEN** the Coder receives the failed check and its log

### Requirement: Review comments return to the workflow

The system SHALL return changes that reviewers request on the pull request to the Coder, marked as the words of a person.

#### Scenario: Changes requested on the platform

- **WHEN** a reviewer requests changes on the pull request
- **THEN** the Coder receives the comments and the pull request is updated with the new change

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
