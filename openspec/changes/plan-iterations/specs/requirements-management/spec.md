# Spec Delta

## Purpose

Keeps track of what the product must do, beyond single work items.

## ADDED Requirements

### Requirement: Requirements are versioned

The system SHALL keep every version of a requirement and link work items to the version they implement.

#### Scenario: Requirement changes

- **WHEN** a requirement changes while work on it runs
- **THEN** the affected work items and tests are listed

### Requirement: The backlog is prioritised

The system SHALL keep for each requirement its level (epic, feature or story), priority, estimate, acceptance criteria and status, and SHALL order the backlog by priority.

#### Scenario: Not prioritised

- **WHEN** a requirement has no priority
- **THEN** it is listed last and is not proposed for an iteration

### Requirement: Requirements are traceable

The system SHALL trace each requirement to its acceptance criteria, work items, pull requests, tests and deployments, and derive its status from them.

#### Scenario: Some criteria covered

- **WHEN** passing tests cover two of four criteria and the work items are merged
- **THEN** the requirement counts as partially delivered, and the two open criteria are named
