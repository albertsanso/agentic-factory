# Spec Delta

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
- **THEN** the Analyst specifies, the requester approves the specification, the Coder implements, the Tester verifies, the factory checks the change, the Reviewer and the Security agent review it, defects and unmet criteria return to the Coder for at most 3 rounds in all, feedback from the pull request returns to the Coder, and a code owner approves the result from tier 2 on, together with security at tier 3

## ADDED Requirements

### Requirement: The requester can be an approver of a specification

The system SHALL know `requester` as a built-in approver, who is the person that submitted the intent of the work item. It SHALL accept it only as the single approver, from tier 0, of a gate after the first stage, whose agent writes a specification and has its changes discarded. A stage whose agent writes a specification SHALL need this gate. It SHALL treat a violation like any other invalid definition.

#### Scenario: Requester on a code gate

- **WHEN** a definition names `requester` as an approver after a stage whose agent writes no specification
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Specification without a gate

- **WHEN** a definition has a stage whose agent writes a specification, and no gate for the requester after it
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Requester among other roles

- **WHEN** a gate names `requester` together with another role, or from a tier above 0
- **THEN** the system does not start, and names the file and the stage

#### Scenario: User with that approver role

- **WHEN** the configuration of the API users gives somebody the approver role `requester`
- **THEN** the system does not start, and says that this name is reserved

### Requirement: Definitions name where feedback returns

The system SHALL let a definition that results in a change name the stage to which feedback from the pull request returns. A definition that names none SHALL return it to its first stage.

#### Scenario: Definition from before

- **WHEN** a definition that was published before this setting existed is read again
- **THEN** it is the same version with the same content, and feedback returns to its first stage

#### Scenario: Unknown stage

- **WHEN** a definition names a stage for feedback that it does not have
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Definition of a review

- **WHEN** a definition that results in a review names a stage for feedback
- **THEN** the system does not start, and names the file and the setting
