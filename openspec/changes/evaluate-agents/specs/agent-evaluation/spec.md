# Spec Delta

## Purpose

Ensures that changes to prompts, models and tools improve the factory rather than silently degrade it.

## ADDED Requirements

### Requirement: Versions are scored before release

The system SHALL score a new agent version on success, cost and duration against the version in use.

#### Scenario: Worse version

- **WHEN** a version scores below the baseline
- **THEN** it cannot be released, and the report names the failed tasks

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
