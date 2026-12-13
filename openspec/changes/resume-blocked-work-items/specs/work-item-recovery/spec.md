# Spec Delta

## Purpose

Lets people bring stopped work back on track without losing what earlier stages produced.

## ADDED Requirements

### Requirement: Blocked work can be answered

The system SHALL let the requester answer a blocked work item, and SHALL pass the answer to the next run of the blocked stage.

#### Scenario: Answer a question

- **WHEN** the requester answers a work item that is blocked in a stage
- **THEN** that stage runs again with the question and the answer, and earlier stages do not

### Requirement: Blocked work can be retried

The system SHALL let a person retry the blocked stage with the changes of the earlier stages in place.

#### Scenario: Retry after an outage

- **WHEN** a person retries a blocked work item
- **THEN** the stage starts in a fresh sandbox that contains the earlier changes

#### Scenario: Retry of work that is not blocked

- **WHEN** a person retries a work item that is in progress or done
- **THEN** the request is rejected and nothing changes

### Requirement: Work can be cancelled

The system SHALL let a person cancel a work item that is not done, and SHALL stop its run.

#### Scenario: Cancel during a run

- **WHEN** a work item is cancelled while an agent works on it
- **THEN** the agent loses its tools, the sandbox is removed and the work item is cancelled

### Requirement: Work can be paused

The system SHALL let a person pause a work item, finish the run that is in progress, and start no further stage until a person resumes it.

#### Scenario: Pause during a run

- **WHEN** a work item is paused while an agent works on it
- **THEN** the run ends normally and its result is kept, but the next stage does not start

#### Scenario: Resume

- **WHEN** a person resumes a paused work item
- **THEN** it continues with the stage that was due
