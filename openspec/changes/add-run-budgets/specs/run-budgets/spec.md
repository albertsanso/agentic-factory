# Spec Delta

## Purpose

Keeps the cost of autonomous work within limits that people set in advance.

## ADDED Requirements

### Requirement: Runs have a budget

The system SHALL assign a cost budget to every run and work item before its first model call.

#### Scenario: No budget configured

- **WHEN** a work item starts without its own budget
- **THEN** the default budget applies

### Requirement: Spent budgets stop work

The system SHALL refuse a model call when the budget of its run or work item is used up.

#### Scenario: Budget used up

- **WHEN** a run asks for a model call after its budget is spent
- **THEN** the call is refused, the work item is blocked and `BudgetExceeded` is recorded

#### Scenario: Budget raised

- **WHEN** a person raises the budget of a blocked work item
- **THEN** the work item can be resumed
