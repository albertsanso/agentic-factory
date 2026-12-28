# Spec Delta

## ADDED Requirements

### Requirement: Numbers of portal versions are separate

The system SHALL number versions published in the portal itself, in a range that definition files cannot use, so that a version that arrives in a file never has the number of one from the portal.

#### Scenario: Upgrade brings a new version

- **WHEN** an operator published a version based on `simple@2.0.0`, and a later release of the factory ships a file for `simple@2.0.1` or `simple@2.1.0`
- **THEN** the system starts, and all versions exist next to each other

#### Scenario: File in the reserved range

- **WHEN** a new file has a version number of the range for the portal
- **THEN** the system does not start, and names the file and the range

### Requirement: Agents of portal versions can disappear

The system SHALL start when the agents that are configured no longer fit a version from the portal. No project SHALL be able to choose that version then, and the system SHALL name the reason and the projects that follow it.

#### Scenario: Role removed

- **WHEN** the system starts without the folder of an agent role that only a portal version names
- **THEN** it starts, the version cannot be chosen, and the log names the role, the version and each project that follows it

## MODIFIED Requirements

### Requirement: Workflows come from configuration

The system SHALL read workflow definitions with stages, agent roles and limits from versioned configuration files, and SHALL also accept versions that a person publishes in the portal. A version from a file is published when the system first starts with its file.

#### Scenario: New stage

- **WHEN** a definition with an extra stage is published as a new version
- **THEN** new work items run that stage without a change to the platform

#### Scenario: Other limit

- **WHEN** a new version allows a different number of rework rounds
- **THEN** new work items are blocked after that number of rounds

#### Scenario: Unchanged process

- **WHEN** the system runs with the definitions that ship with it
- **THEN** the Analyst specifies, the requester approves the specification, the Coder implements, the Tester verifies, the factory checks the change, the Reviewer and the Security agent review it, defects and unmet criteria return to the Coder for at most 3 rounds in all, feedback from the pull request returns to the Coder, and a code owner approves the result from tier 2 on, together with security at tier 3

#### Scenario: Version from the portal

- **WHEN** an operator publishes a version in the portal and the system restarts
- **THEN** the version is still there, without a file, and the projects that follow it keep it

### Requirement: New work uses the highest version

The system SHALL start new work items with the highest version of the configured workflow among the definition files: one workflow is configured for intents, one for reviews of pull requests and one for requests for tests. An intent to a project that was set up SHALL start with the version that the project chose instead. It SHALL compare versions by number, not as text.

#### Scenario: Several versions

- **WHEN** the files define the versions 1.9.0 and 1.10.0 of the configured workflow
- **THEN** new work items start with 1.10.0

#### Scenario: Return to an earlier version

- **WHEN** the file of the highest version is removed and the system restarts
- **THEN** new work items start with the highest version that is left

#### Scenario: Configured workflow is missing

- **WHEN** no file defines the workflow that is configured for intents
- **THEN** the system does not start, and names the workflow and the directory

#### Scenario: Workflow for reviews

- **WHEN** a review of a pull request is requested and the files define the workflows `simple` and `review`
- **THEN** its work item starts with the highest version of `review`, and new intents still start with `simple`

#### Scenario: No workflow for reviews

- **WHEN** no file defines the workflow that is configured for reviews
- **THEN** the system starts, its log says that reviews are not available, and a request for one is refused with that reason

#### Scenario: Workflow for tests

- **WHEN** tests are requested and the files define the workflows `simple` and `tests`
- **THEN** the work item starts with the highest version of `tests`, and new intents still start with `simple`

#### Scenario: No workflow for tests

- **WHEN** no file defines the workflow that is configured for requests for tests
- **THEN** the system starts, its log says that tests cannot be requested, and a request is refused with that reason

#### Scenario: Project with its own version

- **WHEN** a project chose `simple@1.2.0` and the files also define `simple@2.0.0`
- **THEN** an intent to a repository of that project starts with 1.2.0, and one to the default project with 2.0.0

#### Scenario: Higher version from the portal

- **WHEN** the files define `simple@2.0.0`, and an operator publishes `simple@2.0.1000` in the portal
- **THEN** intents of the default project still start with 2.0.0
