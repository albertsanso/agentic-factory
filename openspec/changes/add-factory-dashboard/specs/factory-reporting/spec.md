# Spec Delta

## Purpose

Shows at a glance how well the factory delivers, where work waits and what needs a decision.

## ADDED Requirements

### Requirement: Key figures are reported

The system SHALL report lead time from intent to deployment, the share of pull requests accepted without changes, cost per merged pull request and escaped defects, for a chosen period and set of projects.

#### Scenario: Comparison

- **WHEN** the previous period of the same length has data
- **THEN** each figure shows its change, and whether that is better or worse

#### Scenario: No data

- **WHEN** nothing was merged in the period
- **THEN** the cost per merged pull request is shown as not available, not as zero

### Requirement: Figures lead to their work items

The system SHALL let a person open the work items behind each figure.

#### Scenario: Escaped defects

- **WHEN** a person opens the figure for escaped defects
- **THEN** exactly the counted work items are listed

### Requirement: Work in progress is counted by stage

The system SHALL show how many work items are in each stage, and SHALL tell apart those that agents work on, that wait for a decision and that are blocked.

#### Scenario: Different workflows

- **WHEN** projects use workflows with different stages
- **THEN** every open work item is counted exactly once

#### Scenario: Blocked work

- **WHEN** a work item is blocked by a question or a spent budget
- **THEN** it is counted as blocked, not as work in progress

### Requirement: Pending decisions are listed per person

The system SHALL list for the signed-in user the open gates, blocked work items, proposed iteration scopes and canaries that they can act on, longest waiting first.

#### Scenario: Gate of another team

- **WHEN** a gate waits for approvers that do not include the user
- **THEN** it counts in the total of waiting gates, but not in the user's list

### Requirement: Iteration progress is shown

The system SHALL show for each active iteration how many of its committed requirements are delivered.

#### Scenario: Partially delivered requirement

- **WHEN** a requirement has criteria that no passing test covers
- **THEN** it does not count as delivered

### Requirement: Reports respect project access

The system SHALL include only projects that the user may see in figures, counts and lists.

#### Scenario: Member of one project

- **WHEN** a user belongs to one of three projects
- **THEN** all figures are calculated from that project alone
