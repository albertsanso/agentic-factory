# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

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
