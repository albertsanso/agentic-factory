# Spec Delta

## Purpose

Allows work that is too large for a single agent run and shortens its duration.

## ADDED Requirements

### Requirement: Work is split into tasks

The system SHALL run the tasks of a plan in the order of their dependencies, and independent tasks at the same time.

#### Scenario: Independent tasks

- **WHEN** two tasks do not depend on each other
- **THEN** they run at the same time in separate sandboxes

### Requirement: Changes are brought together

The system SHALL combine the changes of all tasks and verify the result as a whole.

#### Scenario: Conflicting tasks

- **WHEN** two tasks change the same lines
- **THEN** the conflict is resolved by an agent and the combined change is verified

### Requirement: One failure does not waste the rest

The system SHALL keep the results of finished tasks when another task is blocked.

#### Scenario: Blocked task

- **WHEN** one of three tasks is blocked and later resumed
- **THEN** the finished tasks do not run again
