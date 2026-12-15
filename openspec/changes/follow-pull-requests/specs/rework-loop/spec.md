# Spec Delta

## MODIFIED Requirements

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
