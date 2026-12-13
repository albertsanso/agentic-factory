# Spec Delta

## Purpose

Delivers requirements in increments whose scope and result are agreed.

## ADDED Requirements

### Requirement: Iterations have an agreed scope

The system SHALL start an iteration only with a scope that fits its capacity and was approved as the workflow requires.

#### Scenario: Too much scope

- **WHEN** the proposed scope exceeds the capacity
- **THEN** the excess is named and the iteration does not start

#### Scenario: Iteration not active yet

- **WHEN** a project requires iterations and the scope of the next one is not approved
- **THEN** the work items of its requirements do not start

### Requirement: Iterations end with a report

The system SHALL report delivered and open requirements, covered criteria, open findings and cost when an iteration closes.

#### Scenario: Unfinished work

- **WHEN** work is unfinished at the end
- **THEN** it is carried over or returned to the backlog by a recorded decision

#### Scenario: Carried-over requirement

- **WHEN** a partially delivered requirement is carried over
- **THEN** the next iteration marks it and counts only its open criteria

### Requirement: Capacity covers people and agents

The system SHALL measure the capacity of an iteration in review time of people and in agent budget, and SHALL show how much of each the scope uses.

#### Scenario: Review time exhausted

- **WHEN** a requirement fits the agent budget but not the remaining review time
- **THEN** adding it exceeds the capacity, and review time is named as the reason

### Requirement: The scope is proposed with reasons

The system SHALL propose a scope from the goal, priorities, dependencies and capacity, split into work items, and SHALL give the reason for each requirement that it defers.

#### Scenario: Unmet dependency

- **WHEN** a requirement depends on something that is not ready
- **THEN** it is deferred, and the dependency is named

#### Scenario: Person disagrees

- **WHEN** the product owner adds or removes a requirement
- **THEN** their choice stays when the Planner is asked to plan again

### Requirement: Scope changes are controlled

The system SHALL change the scope of an active iteration only after an impact analysis and the approval that the workflow requires.

#### Scenario: New version of a committed requirement

- **WHEN** a committed requirement gets a new version during the iteration
- **THEN** the affected work items, tests and effort are shown, and the old version applies until the change is approved

#### Scenario: Change refused

- **WHEN** the change is not approved
- **THEN** the new version waits in the backlog
