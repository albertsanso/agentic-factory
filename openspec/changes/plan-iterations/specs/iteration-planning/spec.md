# Spec Delta

## Purpose

Delivers requirements in increments whose scope and result are agreed.

## ADDED Requirements

### Requirement: Iterations have an agreed scope

The system SHALL start an iteration only with a scope that fits its capacity and was approved as the workflow requires.

#### Scenario: Too much scope

- **WHEN** the proposed scope exceeds the capacity
- **THEN** the excess is named and the iteration does not start

### Requirement: Iterations end with a report

The system SHALL report delivered and open requirements, covered criteria, open findings and cost when an iteration closes.

#### Scenario: Unfinished work

- **WHEN** work is unfinished at the end
- **THEN** it is carried over or returned to the backlog by a recorded decision
