# work-item-recovery Specification

## Purpose

Lets people bring stopped work back on track without losing what earlier stages produced.

## Requirements

### Requirement: Blocked work can be answered

The system SHALL let a person answer a blocked work item, whatever blocked it, and SHALL run the blocked stage again. Every later run of the work item SHALL receive the reason it was blocked for and the answer, including runs of later stages.

#### Scenario: Answer a question

- **WHEN** a person answers a work item that is blocked in a stage
- **THEN** that stage runs again with the question and the answer, and earlier stages do not

#### Scenario: Later stages know the answer

- **WHEN** the answered stage succeeds and the next stage starts
- **THEN** the agent of the next stage receives the question and the answer too

#### Scenario: Answer survives another failure

- **WHEN** the answered stage fails again and a person retries it
- **THEN** the new run still receives the earlier question and answer

#### Scenario: Empty answer

- **WHEN** a person sends an answer without text
- **THEN** the request is rejected and the work item stays blocked

### Requirement: Blocked work can be retried

The system SHALL let a person retry the blocked stage with the changes of the earlier stages in place.

#### Scenario: Retry after an outage

- **WHEN** a person retries a blocked work item
- **THEN** the stage starts in a fresh sandbox that contains the earlier changes, and nothing from the failed run

#### Scenario: Retried twice

- **WHEN** two people answer or retry the same blocked work item at the same time
- **THEN** one request is accepted, the other is rejected, and the stage runs once

### Requirement: Work can be cancelled

The system SHALL let a person cancel a work item that is not done, and SHALL stop its run. A cancelled work item SHALL stay cancelled and start no further run.

#### Scenario: Cancel during a run

- **WHEN** a work item is cancelled while an agent works on it
- **THEN** the agent loses its tools, its result is ignored, the work item is cancelled, and the sandbox is removed at the latest when its lifetime ends

#### Scenario: Cancel before a run starts

- **WHEN** a work item is cancelled while its run waits for a worker
- **THEN** the run is withdrawn, and if a worker has just taken it, it is stopped and its result is ignored

#### Scenario: Cancel between two stages

- **WHEN** a work item is cancelled after a stage succeeded and before the next one starts
- **THEN** the next stage does not run, and the work item stays cancelled

### Requirement: Work can be paused

The system SHALL let a person pause a work item that has not ended and is not blocked. It SHALL let a run that was already requested finish, even if no worker has taken it yet, and SHALL start no further stage until a person resumes the work item.

#### Scenario: Pause during a run

- **WHEN** a work item is paused while an agent works on it
- **THEN** the run ends normally and its result is kept, but the next stage does not start

#### Scenario: Resume

- **WHEN** a person resumes a paused work item whose next stage is due
- **THEN** it continues with that stage

#### Scenario: Resume before the run ends

- **WHEN** a person resumes a paused work item whose run has not ended
- **THEN** that run continues, no second run starts, and the next stage follows as usual

#### Scenario: The run fails during a pause

- **WHEN** the run of a paused work item fails
- **THEN** the work item is blocked with the reason, and can be answered, retried or cancelled

#### Scenario: The last stage succeeds during a pause

- **WHEN** the last stage of a paused work item succeeds and no gate requires approval
- **THEN** the work item is done

### Requirement: Actions that do not fit the state are rejected

The system SHALL reject an action that the state of the work item does not allow, SHALL tell the person which state it is in, and SHALL change nothing.

#### Scenario: Retry of work that is not blocked

- **WHEN** a person answers or retries a work item that is in progress, awaiting approval, paused, done or cancelled
- **THEN** the request is rejected with its state, and nothing changes

#### Scenario: Cancel of finished work

- **WHEN** a person cancels a work item that is done
- **THEN** the request is rejected and the work item stays done

### Requirement: Late events do not undo an action

The system SHALL ignore what it learns late or repeatedly about an earlier run of a work item.

#### Scenario: Old failure after a retry

- **WHEN** the failure that blocked a work item is processed again after a person retried it
- **THEN** the work item stays in progress and its new run continues

### Requirement: Work that awaits approval can be paused

The system SHALL let a person pause a work item that awaits approval. Its gate SHALL stay open and can be decided, but no stage SHALL start until a person resumes the work item.

#### Scenario: Approved during the pause

- **WHEN** a gate is approved while its work item is paused and another stage follows
- **THEN** that stage starts when a person resumes the work item

#### Scenario: Last gate approved during the pause

- **WHEN** the gate after the last stage is approved while the work item is paused
- **THEN** the work item is done

#### Scenario: Changes requested during the pause

- **WHEN** an approver requests changes while the work item is paused
- **THEN** the work returns with the comment when a person resumes the work item

#### Scenario: Resume before the decision

- **WHEN** a person resumes a paused work item whose gate is still open
- **THEN** it awaits approval again and no run starts

#### Scenario: Gate reached during the pause

- **WHEN** the run of a paused work item succeeds and a gate requires approval
- **THEN** the gate opens and the work item stays paused

### Requirement: Work in delivery can be cancelled and retried

The system SHALL show that a work item is in delivery while its pull request is being opened. It SHALL let people cancel it, and retry it when delivery failed, but not pause or answer it.

#### Scenario: Cancel during delivery

- **WHEN** a person cancels a work item in delivery
- **THEN** the work item is cancelled and no pull request remains open for it; one that opened in between is closed and its branch deleted

#### Scenario: Retry after a failed delivery

- **WHEN** a person retries a work item that was blocked because delivery failed
- **THEN** delivery is tried again with the same change and branch, and no agent runs

#### Scenario: Answer after a failed delivery

- **WHEN** a person answers a work item that was blocked because delivery failed
- **THEN** the answer is rejected, because no agent would read it

#### Scenario: Pause during delivery

- **WHEN** a person pauses a work item in delivery
- **THEN** the request is rejected, because no stage is left to hold back

### Requirement: Work in review can be paused and cancelled

The system SHALL let a person pause and cancel a work item whose pull request is in review. Feedback that arrives during a pause SHALL wait for the resume. Cancelling SHALL close the pull request and delete its branch, unless people pushed commits to it.

#### Scenario: Feedback during a pause

- **WHEN** a review requests changes or a check fails while the work item is paused in review
- **THEN** no agent runs until a person resumes the work item, and then the round runs with that feedback

#### Scenario: Resume without feedback

- **WHEN** a person resumes a work item that was paused in review and no feedback arrived
- **THEN** the work item is in review again and no agent runs

#### Scenario: Cancel in review

- **WHEN** a person cancels a work item in review whose branch holds only commits of the factory
- **THEN** the work item is cancelled, the pull request is closed and its branch is deleted

#### Scenario: Cancel with commits of people

- **WHEN** a person cancels a work item in review whose branch holds commits that people pushed
- **THEN** the work item is cancelled and the pull request is closed, but the branch remains

#### Scenario: Merge during a pause

- **WHEN** the pull request is merged while the work item is paused
- **THEN** the work item is done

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
