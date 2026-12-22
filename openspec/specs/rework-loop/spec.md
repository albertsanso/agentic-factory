# rework-loop Specification

## Purpose

Lets agents correct each other's defects without human help, within a fixed limit.

## Requirements

### Requirement: Failed verification returns to implementation

The system SHALL start the implementation stage again with the findings when verification finds defects in the change of a workflow that results in a change, and SHALL verify the result again. It SHALL keep the changes of the verification, so that tests which show a defect reach the next runs.

#### Scenario: Defect found

- **WHEN** the Tester reports a defect in the change
- **THEN** the Coder runs again with the findings and the current changes, including the tests that the Tester added

#### Scenario: Defect corrected

- **WHEN** the Coder finishes a rework round
- **THEN** the Tester runs again with its earlier findings and the new changes, and the work item is done if it finds no defect

#### Scenario: Tester cannot work

- **WHEN** the Tester reports that it cannot do its job
- **THEN** the work item is blocked and the Coder does not run

#### Scenario: Defects without findings

- **WHEN** an agent reports defects but names none
- **THEN** its answer is not accepted, and it is asked again as for any other unusable answer

#### Scenario: Stage that has nothing to return to

- **WHEN** an agent reports defects in a stage for which the definition of a workflow that results in a change names no stage to return to
- **THEN** the work item is blocked with the findings

#### Scenario: Defects in a review

- **WHEN** an agent reports defects in a stage of a workflow that results in a review
- **THEN** the next stage runs, or the review is posted after the last one, and no rework round starts

### Requirement: Rework rounds are limited

The system SHALL limit the number of rework rounds to the maximum in the workflow definition. One round is one return to implementation because of defects, or because a check of the pull request failed. Rounds SHALL be counted from the start of the work item, or from the last time a person answered it, retried it, requested changes at a gate or requested changes in a review of its pull request.

#### Scenario: Rounds used up

- **WHEN** verification still finds defects after the last allowed round
- **THEN** the work item is blocked with the open findings

#### Scenario: Person continues

- **WHEN** a person answers or retries a work item whose rounds are used up
- **THEN** verification runs again, and if it still finds defects, the Coder runs again with the findings and the answer, for up to the full number of rounds

#### Scenario: Person requests changes

- **WHEN** an approver requests changes after the work item has used rounds
- **THEN** that return counts as no round, and the full number of rounds is allowed again

#### Scenario: Review requests changes

- **WHEN** a reviewer requests changes on the pull request after the work item has used rounds
- **THEN** that return counts as no round, and the full number of rounds is allowed again

#### Scenario: Failed check

- **WHEN** a check of the pull request fails
- **THEN** the return to implementation counts as one round, together with the rounds that verification used

#### Scenario: Repeated event

- **WHEN** the same report of defects is processed more than once
- **THEN** the Coder runs once for it, and it counts as one round

### Requirement: People can intervene in the loop

The system SHALL apply pausing and cancelling to rework rounds as to any other stage.

#### Scenario: Defect found during a pause

- **WHEN** the Tester reports a defect while the work item is paused
- **THEN** the Coder does not run until a person resumes the work item, and then runs with the findings

#### Scenario: Defect found after a cancel

- **WHEN** a work item is cancelled before the report of a defect is processed
- **THEN** the Coder does not run and the work item stays cancelled

### Requirement: Unmet exit criteria return the work

The system SHALL treat unmet exit criteria of a stage like defects that its agent found: the work returns to the stage that the definition names, with the criteria and findings, and the return counts as one rework round. All stages of a work item SHALL share its count of rounds.

#### Scenario: Scan finds a problem

- **WHEN** the Tester finds no defect and a check then finds a problem that holds the stage
- **THEN** the Coder runs again with the finding, and the Tester and the checks follow again

#### Scenario: Rounds used up

- **WHEN** the criteria are still not met after the last allowed round
- **THEN** the work item is blocked with the criteria and the open findings

#### Scenario: Paused during a check

- **WHEN** a work item is paused while its change is checked
- **THEN** neither the Coder nor the next stage runs until a person resumes the work item
