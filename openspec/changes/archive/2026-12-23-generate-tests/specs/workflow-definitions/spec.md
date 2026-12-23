# Spec Delta

## ADDED Requirements

### Requirement: The workflow for tests holds work to test code

The system SHALL NOT start if the workflow that is configured for requests for tests can deliver a change that was not held to test code: if it does not result in a change, if no stage requires that only test code changed, or if an agent of a later stage keeps its changes. It SHALL name the workflow, the setting and the problem.

#### Scenario: No such check

- **WHEN** the workflow configured for tests is `simple`
- **THEN** the system does not start, and says that no stage of it requires the check `test-only`

#### Scenario: Agent after the check

- **WHEN** a stage after the one with the check has an agent that keeps its changes
- **THEN** the system does not start, and names the stage and the agent

## MODIFIED Requirements

### Requirement: New work uses the highest version

The system SHALL start new work items with the highest version of the configured workflow among the definition files: one workflow is configured for intents, one for reviews of pull requests and one for requests for tests. It SHALL compare versions by number, not as text.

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
