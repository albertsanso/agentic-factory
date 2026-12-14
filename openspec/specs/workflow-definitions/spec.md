# workflow-definitions Specification

## Purpose

Makes the delivery process versioned configuration that can change without a platform release.

## Requirements

### Requirement: Workflows come from configuration

The system SHALL read workflow definitions with stages, agent roles and limits from versioned configuration files. A version is published when the system first starts with its file.

#### Scenario: New stage

- **WHEN** a definition with an extra stage is published as a new version
- **THEN** new work items run that stage without a change to the platform

#### Scenario: Other limit

- **WHEN** a new version allows a different number of rework rounds
- **THEN** new work items are blocked after that number of rounds

#### Scenario: Unchanged process

- **WHEN** the system runs with the definition that ships with it
- **THEN** the Coder implements, the Tester verifies, and defects return to the Coder for at most 3 rounds

### Requirement: New work uses the highest version

The system SHALL start new work items with the highest version of the configured workflow among the definition files. It SHALL compare versions by number, not as text.

#### Scenario: Several versions

- **WHEN** the files define the versions 1.9.0 and 1.10.0 of the configured workflow
- **THEN** new work items start with 1.10.0

#### Scenario: Return to an earlier version

- **WHEN** the file of the highest version is removed and the system restarts
- **THEN** new work items start with the highest version that is left

#### Scenario: Configured workflow is missing

- **WHEN** no file defines the configured workflow
- **THEN** the system does not start, and names the workflow and the directory

### Requirement: Invalid definitions are rejected

The system SHALL NOT start with an invalid definition, and SHALL name the file and, if one is concerned, the stage. A definition is invalid if it names an unknown agent role, repeats a stage, has no stages, returns defects to a stage that is not earlier, or has a malformed name, version or limit. It SHALL publish none of the definitions then.

#### Scenario: Unknown role

- **WHEN** a definition names an agent role that is not configured
- **THEN** it is rejected with the file and the stage, and no work starts with it

#### Scenario: Repeated stage

- **WHEN** a definition uses the same stage ID twice
- **THEN** it is rejected with the file and the stage

#### Scenario: Valid and invalid files together

- **WHEN** one of two new definitions is invalid
- **THEN** neither is published

### Requirement: Unknown settings are rejected

The system SHALL reject a definition with a setting that it does not support, so that nobody relies on a rule that is not applied.

#### Scenario: Gate that is not supported

- **WHEN** a stage of a definition asks for a human gate, which the system cannot open yet
- **THEN** the definition is rejected with the file, the stage and the setting

### Requirement: Published versions do not change

The system SHALL reject a definition that reuses a published version with different content, and a version that two files define.

#### Scenario: Changed content

- **WHEN** the stages, roles or limits of a published version are changed in its file
- **THEN** the system does not start, and says that this version is published and a change needs a new one

#### Scenario: Same content

- **WHEN** only comments or formatting in the file of a published version change
- **THEN** it is accepted

#### Scenario: Version defined twice

- **WHEN** two files define the same version of the same workflow
- **THEN** it is rejected with both files

### Requirement: Running work keeps its version

The system SHALL finish each work item with the workflow version it started with, including after a person answers, retries or resumes it.

#### Scenario: Version changes meanwhile

- **WHEN** a new version is published while a work item runs
- **THEN** that work item continues with the old version

#### Scenario: File removed meanwhile

- **WHEN** the file of a version is removed while a work item that started with it runs
- **THEN** that work item still finishes with that version

#### Scenario: Retry after a new version

- **WHEN** a work item is blocked, a new version is published, and a person retries the work item
- **THEN** the blocked stage runs again and the rest of the old version follows

#### Scenario: Work from before versions were recorded

- **WHEN** the system is upgraded while a work item that recorded no version is unfinished
- **THEN** it finishes with the workflow that was built in before

### Requirement: The version of a work item is visible

The system SHALL show the name and version of the workflow with each work item.

#### Scenario: Look up a work item

- **WHEN** a person reads a work item that started with version 1.0.0 of the workflow `simple`
- **THEN** the answer contains `simple@1.0.0`, also after a newer version was published
