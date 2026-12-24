# Spec Delta

## ADDED Requirements

### Requirement: Blocked tasks are resumed together

When a person answers or retries a work item that is blocked by its tasks, the system SHALL run every blocked task again and then those that wait for them, and SHALL NOT run a finished task again. Every later run SHALL receive the answer.

#### Scenario: Answer for one of two blocked tasks

- **WHEN** two tasks are blocked and a person answers
- **THEN** both run again with the reasons and the answer, on top of the changes that were merged

#### Scenario: Retry after a merge that could not run

- **WHEN** a task finished but its merge could not run, and a person retries
- **THEN** the merge is tried again, and the task does not run again

### Requirement: Pausing holds back tasks

While a work item is paused, the system SHALL let the runs of tasks and their merges finish, and SHALL start no further task until a person resumes the work item.

#### Scenario: Task becomes ready during the pause

- **WHEN** the last dependency of a task is merged while the work item is paused
- **THEN** the task starts when a person resumes the work item

#### Scenario: All tasks finish during the pause

- **WHEN** the last task is merged while the work item is paused
- **THEN** the next stage starts when a person resumes the work item

#### Scenario: Conflict during the pause

- **WHEN** a merge finds a conflict while the work item is paused
- **THEN** the agent that resolves it starts when a person resumes the work item

### Requirement: Cancelling stops every task

When a work item is cancelled, the system SHALL stop the runs of all its tasks and its merges, and SHALL start no further one.

#### Scenario: Cancel with three running tasks

- **WHEN** a work item is cancelled while three tasks run
- **THEN** all three agents lose their tools, their results are ignored, and their sandboxes are removed
