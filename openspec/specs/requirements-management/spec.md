# requirements-management Specification

## Purpose

Keeps track of what the product must do, beyond single work items.

## Requirements

### Requirement: Projects have requirements

The system SHALL let everybody who may submit intents to a project that was set up write its requirements. Each SHALL have a number that is unique in the project, a title, a description, a level (epic, feature or story), an owner who may submit intents to the project, and acceptance criteria with a text and an ID that is unique in the requirement. A feature or story SHALL also name one repository of the project before work on it can start. The default project SHALL have no requirements.

#### Scenario: Several repositories

- **WHEN** something that the product must do needs changes in two repositories
- **THEN** it is an epic with a feature or story for each repository

#### Scenario: Outsider

- **WHEN** a requester who is not a member of the project asks for one of its requirements
- **THEN** the answer is the same as for a requirement that does not exist

#### Scenario: Default project

- **WHEN** a person writes a requirement for the default project
- **THEN** it is refused, and the answer says that a project must be set up first

### Requirement: Requirements are versioned

The system SHALL keep every version of a requirement and link work items to the version they implement. Title, description, repository, dependencies and acceptance criteria SHALL belong to the version. Priority, owner and place in an epic SHALL change without a new version.

#### Scenario: Requirement changes

- **WHEN** a requirement changes while work on it runs
- **THEN** the affected work items and tests are listed, and that work keeps the version it started with

#### Scenario: Two people change it

- **WHEN** a person saves a change to a version that is no longer the latest
- **THEN** it is refused, and nothing is overwritten

### Requirement: The backlog is prioritised

The system SHALL keep for each requirement its level (epic, feature or story), priority, estimate, acceptance criteria and status, and SHALL order the backlog by priority. The estimate SHALL be the number of work items that the requirement is split into.

#### Scenario: Not prioritised

- **WHEN** a requirement has no priority
- **THEN** it is listed last and is not proposed for an iteration

#### Scenario: Not split yet

- **WHEN** nobody has split a requirement into work items
- **THEN** it is shown as not estimated, and counts as one work item

### Requirement: Requirements are split into work items

The system SHALL let a person split a version of a feature or story into at most 10 work items, each with a title, what to do, the criteria that it serves and the ones that it waits for. It SHALL refuse a split that leaves out a criterion, names an unknown one, or has a circle.

#### Scenario: Criterion left out

- **WHEN** no work item of a split serves one of the criteria
- **THEN** the split is refused, and the criterion is named

### Requirement: Work starts from requirements

The system SHALL create the work items of a requirement itself, with the owner of the requirement as their requester, and SHALL start each one once those that it waits for are done. In a project with continuous flow, a person SHALL be able to start a requirement at any time.

#### Scenario: Continuous flow

- **WHEN** a person starts a requirement that is split into two independent work items
- **THEN** both start, and each names the requirement and its version

#### Scenario: Work items that wait

- **WHEN** the second work item of a requirement waits for the first
- **THEN** it starts when the first is done, from a commit that has its change if the repository delivers pull requests

#### Scenario: Project with iterations

- **WHEN** a person starts a requirement by itself in a project with timeboxed iterations
- **THEN** it is refused, and the answer says that work starts with an iteration

#### Scenario: No specification stage

- **WHEN** the workflow version of the project has no specification stage
- **THEN** no requirement can be started or committed, and the reason is shown, as nothing would link its criteria to tests

### Requirement: Requirements are traceable

The system SHALL trace each requirement to its criteria, work items, pull requests, tests and deployments, and derive its status from them: open, planned, in progress, partially delivered, delivered or deployed. Nobody SHALL be able to set it. A criterion SHALL count as covered when every work item that serves it is done and the Tester named a passing test for it in each. A requirement SHALL count as deployed when it is delivered and all its work items reached production.

#### Scenario: Some criteria covered

- **WHEN** passing tests cover two of four criteria and the work items are merged
- **THEN** the requirement counts as partially delivered, and the two open criteria are named

#### Scenario: Everything covered

- **WHEN** all work items are done and passing tests cover every criterion
- **THEN** the requirement counts as delivered

#### Scenario: Delivered requirement gets a new version

- **WHEN** a new version changes one criterion of a delivered requirement and leaves the others
- **THEN** only the changed criterion is open again

#### Scenario: Release in production

- **WHEN** the releases with all work items of a delivered requirement reached production
- **THEN** the requirement counts as deployed, and names the versions

#### Scenario: Part in production

- **WHEN** one of two work items of a delivered requirement reached production
- **THEN** the requirement still counts as delivered, and shows which work item is not deployed

#### Scenario: Criterion verified by a person

- **WHEN** a release was signed with a statement in place of a test for a criterion
- **THEN** the criterion still counts as not covered by a test, and the requirement as partially delivered

#### Scenario: Project without releases

- **WHEN** a person reads a delivered requirement of a project whose workflow has no releases
- **THEN** it says that deployments are not recorded
