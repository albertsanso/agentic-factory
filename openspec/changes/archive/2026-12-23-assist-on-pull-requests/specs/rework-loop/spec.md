# Spec Delta

## MODIFIED Requirements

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
