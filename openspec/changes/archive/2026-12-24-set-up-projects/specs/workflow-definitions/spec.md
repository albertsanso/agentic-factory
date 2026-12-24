# Spec Delta

## ADDED Requirements

### Requirement: Definitions can be described

The system SHALL let a definition say in its file what it is for, and SHALL show this with the version. The description is not part of what is published: changing it SHALL NOT need a new version.

#### Scenario: Description changed

- **WHEN** only the description in the file of a published version changes
- **THEN** the system starts, and shows the new description

#### Scenario: No description

- **WHEN** a definition has no description
- **THEN** it is valid, and is shown by its name, its version and its stages

## MODIFIED Requirements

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
