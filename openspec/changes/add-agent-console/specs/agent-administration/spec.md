# Spec Delta

## Purpose

Lets platform engineers create agent versions, see which ones do the work and how well, and decide on releases.

## ADDED Requirements

### Requirement: Versions in use are visible

The system SHALL list each agent version in use with its role, model, tools, autonomy, latest evaluation score, average cost per task and rollout state.

#### Scenario: Two versions of one role

- **WHEN** a new version of the Coder gets a share of the work
- **THEN** both versions are listed, each with its share

#### Scenario: Never evaluated

- **WHEN** a version has no evaluation
- **THEN** its score is shown as missing, not as zero

### Requirement: Canaries are compared with their baseline

The system SHALL compare a canary with its baseline on the share of pull requests accepted without changes, rework rounds, cost per task and run time, with the number of work items and the period behind the figures.

#### Scenario: Few results

- **WHEN** the canary has fewer results than the configured minimum
- **THEN** the comparison says that it is not conclusive yet

### Requirement: Versions can be created

The system SHALL let an authorised person, and never an agent, create a version from an existing one by changing its prompt, model, effort, tools or limits, and publish it directly.

#### Scenario: New prompt

- **WHEN** a person publishes a version with a changed prompt
- **THEN** it is registered without a restart and cannot be changed, and the record names the person, the time and the difference

#### Scenario: Agent tries to publish

- **WHEN** a request to publish carries the identity of a run or an agent worker
- **THEN** it is refused and recorded

### Requirement: Published versions wait for their evaluation

The system SHALL give no work to a published version until it has passed its evaluation or, if its role has no suite, until an authorised person released it with a reason.

#### Scenario: Not evaluated yet

- **WHEN** a work item starts after a version was published and before it was evaluated
- **THEN** the run uses the version that was in use before

### Requirement: Evaluations can be started

The system SHALL let an authorised person run the evaluation suites for a version and see the score of each suite.

#### Scenario: Evaluation running

- **WHEN** an evaluation of the same version and suites is already running
- **THEN** its progress is shown and no second one starts

### Requirement: People promote versions

The system SHALL give all work to a canary only when an authorised person promotes it, and only if it passed its evaluation on every suite of its role.

#### Scenario: One suite below baseline

- **WHEN** a version failed its evaluation on one suite
- **THEN** it cannot be promoted, and the suite is named

### Requirement: Versions can be rolled back

The system SHALL let an authorised person return all new runs to the previous version at any time, and SHALL record who did it and why.

#### Scenario: Runs in progress

- **WHEN** a version is rolled back while it works on runs
- **THEN** those runs finish with it, and new runs use the previous version
