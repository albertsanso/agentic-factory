# Spec Delta

## ADDED Requirements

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
