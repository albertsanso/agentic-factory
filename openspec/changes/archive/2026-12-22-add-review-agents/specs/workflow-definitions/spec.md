# Spec Delta

## ADDED Requirements

### Requirement: Stages can have exit criteria

The system SHALL let a definition set exit criteria for a stage: the checks to run, the lowest severity of a finding that holds the stage, and a minimum coverage of the changed files. The criteria SHALL be evaluated after the agent of the stage succeeded and before its gate opens.

#### Scenario: Criteria before the gate

- **WHEN** a stage with exit criteria and a gate succeeds but its criteria are not met
- **THEN** no gate opens and nobody is asked

#### Scenario: Stage without criteria

- **WHEN** a stage has no exit criteria, as in the versions 1.0.0 and 1.1.0 of the workflow `simple`
- **THEN** the work goes on after the stage without a check, as before

### Requirement: Exit criteria are validated

The system SHALL reject a definition whose exit criteria name an unknown check or severity, set a minimum coverage that is not a percentage, or belong to a stage that names no stage to return to. It SHALL treat it like any other invalid definition.

#### Scenario: Unknown check

- **WHEN** the exit criteria of a stage name a check that the system does not have
- **THEN** the system does not start, and names the file, the stage and the check

#### Scenario: Nothing to return to

- **WHEN** a stage has exit criteria but no rework stage
- **THEN** the definition is rejected with the file and the stage

## MODIFIED Requirements

### Requirement: Workflows come from configuration

The system SHALL read workflow definitions with stages, agent roles and limits from versioned configuration files. A version is published when the system first starts with its file.

#### Scenario: New stage

- **WHEN** a definition with an extra stage is published as a new version
- **THEN** new work items run that stage without a change to the platform

#### Scenario: Other limit

- **WHEN** a new version allows a different number of rework rounds
- **THEN** new work items are blocked after that number of rounds

#### Scenario: Unchanged process

- **WHEN** the system runs with the definitions that ship with it
- **THEN** the Coder implements, the Tester verifies, the factory checks the change, the Reviewer and the Security agent review it, defects and unmet criteria return to the Coder for at most 3 rounds in all, and a code owner approves the result from tier 2 on, together with security at tier 3
