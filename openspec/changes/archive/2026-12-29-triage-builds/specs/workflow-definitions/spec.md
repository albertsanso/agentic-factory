# Spec Delta

## MODIFIED Requirements

### Requirement: New work uses the highest version

The system SHALL start new work items with the highest version of the configured workflow among the definition files: one workflow is configured for intents, one for reviews of pull requests, one for requests for tests and one for diagnoses of failed builds. An intent to a project that was set up SHALL start with the version that the project chose instead. It SHALL compare versions by number, not as text.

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

#### Scenario: No workflow for diagnoses

- **WHEN** no file defines the workflow that is configured for diagnoses, and no repository is watched
- **THEN** the system starts, its log says that failed builds cannot be diagnosed, and a request is refused with that reason

### Requirement: Definitions say what they result in

The system SHALL let a definition say whether its result is a change, a review of a pull request or a diagnosis of a failed build. A definition that says nothing SHALL result in a change. Intents SHALL use only workflows that result in a change, requests for a review only those that result in a review, and diagnoses only those that result in a diagnosis.

#### Scenario: Definition from before

- **WHEN** a definition that was published before results could be named is read again
- **THEN** it is the same version with the same content, and results in a change

#### Scenario: Wrong kind configured

- **WHEN** the workflow configured for reviews results in a change, or the one for intents in a review
- **THEN** the system does not start, and names the workflow and the setting

#### Scenario: Wrong kind for diagnoses

- **WHEN** the workflow configured for diagnoses results in a review
- **THEN** the system does not start, and names the workflow and the setting

### Requirement: Definitions of reviews are validated

The system SHALL reject a definition that results in a review or a diagnosis and has a stage with rework, exit criteria or a gate, or a stage whose agent keeps its changes. A definition that results in a diagnosis SHALL have exactly one stage, whose agent produces a diagnosis. The system SHALL treat a violation like any other invalid definition.

#### Scenario: Review with rework

- **WHEN** a stage of a definition that results in a review names a stage to return to
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Agent that keeps its changes

- **WHEN** a definition that results in a review has a stage whose agent keeps its changes, such as `coder`
- **THEN** the system does not start, and names the file, the stage and the agent

#### Scenario: Agent that writes no diagnosis

- **WHEN** the stage of a definition that results in a diagnosis has an agent that produces a report
- **THEN** the system does not start, and names the file, the stage and the agent
