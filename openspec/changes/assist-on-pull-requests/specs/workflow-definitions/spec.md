# Spec Delta

## ADDED Requirements

### Requirement: Definitions say what they result in

The system SHALL let a definition say whether its result is a change or a review of a pull request. A definition that says nothing SHALL result in a change. Intents SHALL use only workflows that result in a change, and requests for a review only those that result in a review.

#### Scenario: Definition from before

- **WHEN** a definition that was published before results could be named is read again
- **THEN** it is the same version with the same content, and results in a change

#### Scenario: Wrong kind configured

- **WHEN** the workflow configured for reviews results in a change, or the one for intents in a review
- **THEN** the system does not start, and names the workflow and the setting

### Requirement: Definitions of reviews are validated

The system SHALL reject a definition that results in a review and has a stage with rework, exit criteria or a gate, or a stage whose agent keeps its changes. It SHALL treat it like any other invalid definition.

#### Scenario: Review with rework

- **WHEN** a stage of a definition that results in a review names a stage to return to
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Agent that keeps its changes

- **WHEN** a definition that results in a review has a stage whose agent keeps its changes, such as `coder`
- **THEN** the system does not start, and names the file, the stage and the agent

## MODIFIED Requirements

### Requirement: New work uses the highest version

The system SHALL start new work items with the highest version of the configured workflow among the definition files: one workflow is configured for intents and one for reviews of pull requests. It SHALL compare versions by number, not as text.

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
