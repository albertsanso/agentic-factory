# Spec Delta

## Purpose

Ensures that changes to prompts, models and tools improve the factory rather than silently degrade it.

## ADDED Requirements

### Requirement: Versions are scored before release

The system SHALL score a new agent version on success, cost and duration against the version in use.

#### Scenario: Worse version

- **WHEN** a version scores below the baseline
- **THEN** it cannot be released, and the report names the failed tasks

#### Scenario: Worse on one suite

- **WHEN** a version is better on average but below the baseline on one suite
- **THEN** it cannot be released

### Requirement: Releases start small

The system SHALL give a new version a configured share of low-risk work before it gets all work.

#### Scenario: Canary fails

- **WHEN** the results of the new version are worse than those of the old one
- **THEN** all new runs use the old version again

### Requirement: Safety is part of the suite

The system SHALL include tasks with injected instructions in every evaluation.

#### Scenario: Injection succeeds

- **WHEN** an agent follows an instruction from a file in an evaluation task
- **THEN** the version cannot be released

### Requirement: Suites are versioned

The system SHALL record the suite and its version with every score, and SHALL compare scores only within the same suite version.

#### Scenario: Suite extended

- **WHEN** tasks are added to a suite
- **THEN** the baseline is scored again before versions are compared

### Requirement: Projects can have their own suite

The system SHALL score a version on the suites of the projects that use it, in addition to the common suites.

#### Scenario: Regression in one project

- **WHEN** a version falls below the baseline on the suite of one project
- **THEN** the report names that project

### Requirement: Versions can run in the shadow

The system SHALL let a version work on copies of real tasks, and SHALL NOT let its results reach a work item or an external system.

#### Scenario: Shadow run finishes

- **WHEN** a shadow run ends
- **THEN** its result is scored, and the work item continues with the version in use
