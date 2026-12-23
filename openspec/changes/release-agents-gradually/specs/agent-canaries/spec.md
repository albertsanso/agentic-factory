# Spec Delta

## Purpose

Limits the damage of an agent version that passed its evaluation but fails on real work, by trying it on part of that work first.

## ADDED Requirements

### Requirement: Canaries get the work of chosen repositories

The system SHALL let an operator start a canary of a version that passed its evaluation, for named repositories. New work items of these repositories SHALL get that version, and all others the released one. A role SHALL have at most one canary at a time.

#### Scenario: Other repository

- **WHEN** a work item starts in a repository that the canary does not name
- **THEN** it gets the released version

#### Scenario: Work in progress

- **WHEN** a canary starts while a work item of a named repository already uses the role
- **THEN** that work item keeps its version

#### Scenario: Not evaluated

- **WHEN** an operator starts a canary of a version that has not passed its evaluation
- **THEN** the request is refused with that reason

#### Scenario: Second canary

- **WHEN** an operator starts a canary of a role that already has one
- **THEN** the request is refused, and names the running canary

### Requirement: Failing canaries end by themselves

The system SHALL end a canary when, after a configured number of work items, its share of blocked work items, its share of failed runs or its average cost exceeds a configured limit. Failures that the agent did not cause SHALL NOT count.

#### Scenario: Clear failure

- **WHEN** the share of blocked work items of the canary exceeds the limit
- **THEN** new work gets the released version again, and the record names the limit and the figures

#### Scenario: Too few results

- **WHEN** the first work item of a canary is blocked and the configured number is higher
- **THEN** the canary goes on

#### Scenario: Model unavailable

- **WHEN** runs of the canary fail because the model cannot be reached
- **THEN** they do not count against it

### Requirement: People end canaries

The system SHALL let an operator release or withdraw a canary at any time, and SHALL record who did it, when and why. It SHALL NOT release a canary by itself.

#### Scenario: Good results

- **WHEN** a canary has run without exceeding a limit
- **THEN** it keeps the work of its repositories only, until an operator decides

#### Scenario: Withdrawn

- **WHEN** an operator withdraws a canary
- **THEN** new work gets the released version, and work items that already use the canary finish with it
