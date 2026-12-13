# Spec Delta

## Purpose

Provides the figures behind budgets, cost reports and comparisons between agent versions.

## ADDED Requirements

### Requirement: Model calls are metered

The system SHALL record run, role, model, input, cached input and output tokens, and cost for each model call.

#### Scenario: Answered call

- **WHEN** a model call completes
- **THEN** its usage is recorded under the model that answered

#### Scenario: Declined or truncated call

- **WHEN** a call is declined or cut off
- **THEN** the tokens that the provider bills are recorded too

### Requirement: Cost is visible per work item

The system SHALL report the usage and cost of a work item and of each of its runs.

#### Scenario: Two attempts

- **WHEN** a run needed two attempts
- **THEN** the cost of both is included
