# Spec Delta

## Purpose

Lets agents correct each other's defects without human help, within a fixed limit.

## ADDED Requirements

### Requirement: Failed verification returns to implementation

The system SHALL start the implementation stage again with the findings when verification finds defects in the change.

#### Scenario: Defect found

- **WHEN** the Tester reports a defect in the change
- **THEN** the Coder runs again with the findings and the current changes

#### Scenario: Tester cannot work

- **WHEN** the Tester reports that it cannot do its job
- **THEN** the work item is blocked and the Coder does not run

### Requirement: Rework rounds are limited

The system SHALL limit the number of rework rounds to the maximum in the workflow definition.

#### Scenario: Rounds used up

- **WHEN** verification fails in the last allowed round
- **THEN** the work item is blocked with the open findings
