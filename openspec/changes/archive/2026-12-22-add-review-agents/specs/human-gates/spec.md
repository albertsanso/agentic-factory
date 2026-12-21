# Spec Delta

## MODIFIED Requirements

### Requirement: Gates show their evidence

The system SHALL attach the results that the decision rests on to a gate, each marked as passed or as needing attention, and SHALL keep them with the decision. They include the tier with its reasons, the latest report of each stage, and the findings of the latest verification of each stage, with those that a person accepted.

#### Scenario: Reports of the stages

- **WHEN** a gate opens after the Tester succeeded
- **THEN** its evidence holds the latest reports of the Coder and the Tester, and the tier with its reasons

#### Scenario: Open point

- **WHEN** a check that does not block has an open point, such as a file that was deleted, a binary file that cannot be reviewed as text, or a tier that an agent raised
- **THEN** the evidence names it as needing attention

#### Scenario: Evidence later

- **WHEN** later runs change the work after a gate was decided
- **THEN** the evidence of that gate stays as it was

#### Scenario: Findings that do not hold the change

- **WHEN** a gate opens for a change that deletes a test
- **THEN** its evidence names the finding as needing attention

#### Scenario: Accepted finding

- **WHEN** a gate opens for a change with an accepted finding
- **THEN** its evidence names the finding, who accepted it and why
