# Spec Delta

## ADDED Requirements

### Requirement: Stages can have a gate

The system SHALL let a definition set a gate after a stage, with the approver roles, the lowest tier from which each is required, and the stage to which requested changes return.

#### Scenario: Role from a tier on

- **WHEN** a gate requires `code-owner` from tier 2 and `security` from tier 3 on
- **THEN** tier 1 asks nobody, tier 2 asks the code owner, and tier 3 asks both

#### Scenario: Process without approvals

- **WHEN** the highest version of the configured workflow has no gate
- **THEN** new work finishes without asking a person

#### Scenario: Role that nobody has

- **WHEN** the system starts with a gate for a role that no API user has
- **THEN** it starts, and its log names the workflow, the stage and the role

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
- **THEN** the Coder implements, the Tester verifies, defects return to the Coder for at most 3 rounds, and a code owner approves the result from tier 2 on, together with security at tier 3

### Requirement: Invalid definitions are rejected

The system SHALL NOT start with an invalid definition, and SHALL name the file and, if one is concerned, the stage. A definition is invalid if it names an unknown agent role, repeats a stage, has no stages, returns defects to a stage that is not earlier, has a gate without approvers or with a malformed role or tier, returns requested changes to a later or unknown stage, or has a malformed name, version or limit. It SHALL publish none of the definitions then.

#### Scenario: Unknown role

- **WHEN** a definition names an agent role that is not configured
- **THEN** it is rejected with the file and the stage, and no work starts with it

#### Scenario: Repeated stage

- **WHEN** a definition uses the same stage ID twice
- **THEN** it is rejected with the file and the stage

#### Scenario: Gate that returns forward

- **WHEN** a gate returns requested changes to a stage after its own
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Gate without approvers

- **WHEN** a gate names no approver role
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Valid and invalid files together

- **WHEN** one of two new definitions is invalid
- **THEN** neither is published

### Requirement: Unknown settings are rejected

The system SHALL reject a definition with a setting that it does not support, so that nobody relies on a rule that is not applied.

#### Scenario: Gate that is not supported

- **WHEN** a gate of a definition has a setting that the system does not know, such as one that switches off the separation of duties
- **THEN** the definition is rejected with the file, the stage and the setting

### Requirement: Published versions do not change

The system SHALL reject a definition that reuses a published version with different content, and a version that two files define.

#### Scenario: Changed content

- **WHEN** the stages, roles, limits or gates of a published version are changed in its file
- **THEN** the system does not start, and says that this version is published and a change needs a new one

#### Scenario: Same content

- **WHEN** only comments or formatting in the file of a published version change
- **THEN** it is accepted

#### Scenario: Version defined twice

- **WHEN** two files define the same version of the same workflow
- **THEN** it is rejected with both files
