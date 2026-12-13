# Spec Delta

## Purpose

Makes agent behaviour a versioned artifact that can be compared, pinned and reverted.

## ADDED Requirements

### Requirement: Agents are versioned

The system SHALL identify each agent definition by role and version, and SHALL NOT change a published version.

#### Scenario: Edited prompt

- **WHEN** the prompt of a published version is edited without a new version
- **THEN** the definition is rejected

### Requirement: Runs record their agent version

The system SHALL store the agent version with every run and keep it for all attempts.

#### Scenario: New version between attempts

- **WHEN** a new version is published after the first attempt fails
- **THEN** the second attempt uses the version of the first

### Requirement: Definitions are consistent across processes

The system SHALL apply the prompt, model and tools of the same version in every process that takes part in a run.

#### Scenario: Processes restart at different times

- **WHEN** the worker has read a new version and the tool gateway has not
- **THEN** the run uses one version throughout, or does not start
