# intent-intake Specification

## Purpose

Defines which intents the factory accepts, so that requesters learn about mistakes at submission and not after agents have started.

## Requirements

### Requirement: Intents name a configured repository

The system SHALL accept an intent only if its repository is configured and the requester has access to its project, and SHALL tell the requester which field is wrong otherwise.

#### Scenario: Unknown repository

- **WHEN** an intent names a repository that is not configured
- **THEN** it is rejected with a client error that names the repository, and no work item is created

#### Scenario: Known repository

- **WHEN** an intent names a configured repository
- **THEN** it is accepted and a work item is created

#### Scenario: Repository of another project

- **WHEN** a requester names a repository of a project that they are not a member of
- **THEN** the answer is the same as for a repository that is not configured, and no work item is created

### Requirement: Configured repositories can be listed

The system SHALL list to a user the names of the configured repositories whose project they have access to, without revealing their URLs.

#### Scenario: List repositories

- **WHEN** a requester asks for the repositories
- **THEN** the names are returned, and no URL or credential is revealed

#### Scenario: Other projects

- **WHEN** a requester asks for the repositories, and some belong to projects that they are not a member of
- **THEN** those are left out

### Requirement: Urgent work can run outside an iteration

The system SHALL accept an intent to a project whose workflow requires iterations only with a reason why it cannot wait for the next one. Such work SHALL pass the same stages, checks and gates as any other. In every other project an intent SHALL need no reason.

#### Scenario: Hotfix

- **WHEN** a requester submits an intent with a reason to a project that requires iterations
- **THEN** its work starts at once, whether an iteration is active or not, and the reason is shown with the work item

#### Scenario: Reason missing

- **WHEN** a requester submits an intent without a reason to such a project
- **THEN** it is rejected with a client error that names the reason as missing, and no work item is created

#### Scenario: Reviews and tests

- **WHEN** a person requests the review of a pull request, or tests, in such a project
- **THEN** no reason is needed
