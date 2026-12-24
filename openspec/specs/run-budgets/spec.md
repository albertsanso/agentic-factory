# run-budgets Specification

## Purpose

Keeps the cost of autonomous work within limits that people set in advance.

## Requirements

### Requirement: Runs have a budget

The system SHALL assign a cost budget in US dollars to every work item, and one to every run of it, before its first model call. All attempts of a run share the budget of the run, and all runs of a work item share the budget of the work item.

#### Scenario: No budget configured

- **WHEN** a work item starts without its own budget
- **THEN** the budgets of its project apply, and the default budgets where the project sets none

#### Scenario: Default changes later

- **WHEN** the default budgets, or those of its project, are changed after a work item made its first model call
- **THEN** the budgets of that work item stay the same

#### Scenario: Second attempt

- **WHEN** a run needs a second attempt
- **THEN** the cost of the first attempt counts towards the budget of the run

#### Scenario: Next run

- **WHEN** a further run of the work item starts, for a later stage, a rework round or a retry
- **THEN** it has the full budget of a run, and the cost of the earlier runs counts towards the budget of the work item

### Requirement: Spent budgets stop work

The system SHALL refuse a model call when the recorded cost of its run or work item has reached the budget. A call that was accepted is not cut off, so the cost can exceed the budget of a run by that of one call, and the budget of a work item by that of one call for each of its runs that work at the same time.

#### Scenario: Budget used up

- **WHEN** a run asks for a model call after its budget is spent
- **THEN** the call is refused without reaching the provider, the work item is blocked and `BudgetExceeded` is recorded

#### Scenario: Budget of the work item used up

- **WHEN** the budget of the work item is spent while its run has budget left
- **THEN** the call is refused in the same way

#### Scenario: Last call of a run

- **WHEN** the answer that uses up a budget also finishes the run
- **THEN** the result of the run is kept

#### Scenario: Refused repeatedly

- **WHEN** the same run asks again after a refusal
- **THEN** the call is refused again, and `BudgetExceeded` is recorded once for this run

#### Scenario: Cost not yet recorded

- **WHEN** a run asks for a model call while the cost of its previous call is still being reported
- **THEN** that cost counts towards the budget too

#### Scenario: Cost unknown

- **WHEN** a model without a price answered a call
- **THEN** that call does not count towards the budgets, and the maximum number of model calls per run still applies

#### Scenario: Unknown run

- **WHEN** a model call names a run that does not exist
- **THEN** the call is refused

#### Scenario: Budget of the work item used up while tasks run

- **WHEN** the budget of a work item is spent while three of its tasks run
- **THEN** the next call of each is refused, and the work item is blocked once, when all three have ended

### Requirement: People see why work stopped

The system SHALL give as the reason of the block which budget is used up, its amount and what was spent.

#### Scenario: Reason of the block

- **WHEN** a work item is blocked because a budget is used up
- **THEN** its blocked reason names the run or the work item, the budget and the cost

### Requirement: Budgets are visible and can be changed

The system SHALL show the budgets of a work item with its cost so far and what is left, and SHALL let a person change both budgets at any time.

#### Scenario: Budget raised

- **WHEN** a person raises the budget of a blocked work item
- **THEN** the work item can be resumed with a retry or an answer, and its agent gets its model calls

#### Scenario: Retried without raising the budget

- **WHEN** a person retries a work item whose own budget is used up, without raising it
- **THEN** it is blocked again without a model call

#### Scenario: Changed during a run

- **WHEN** a person changes a budget while an agent works
- **THEN** the new amount applies from the next model call, also if it is lower than what was spent

#### Scenario: Own budget from the start

- **WHEN** a person sets the budgets of a work item before its first model call
- **THEN** these apply instead of the defaults

#### Scenario: Amount that is not possible

- **WHEN** a person sets a budget that is missing, zero or negative
- **THEN** the request is rejected and nothing changes

#### Scenario: Unknown work item

- **WHEN** a person asks for or sets the budget of a work item that does not exist
- **THEN** the request is rejected as not found

### Requirement: Budgets hold during an outage

The system SHALL keep agents within what was left of the budgets when they could last be checked while the control plane is unreachable, counting the calls that the same run made since. A run without any earlier check SHALL wait.

#### Scenario: Budget left

- **WHEN** the control plane is unreachable and the run has budget left according to the last check and its calls since
- **THEN** its model calls are answered

#### Scenario: Budget used up during the outage

- **WHEN** a run uses up what was left while the control plane is unreachable
- **THEN** no further call reaches the provider, and the run is asked to try again later, when the recorded cost decides

#### Scenario: Run that was never checked

- **WHEN** the gateway has not checked the budget of a run before and cannot reach the control plane
- **THEN** no call reaches the provider, and the run is asked to try again later

#### Scenario: Tasks run during the outage

- **WHEN** several runs of a work item work while the control plane is unreachable
- **THEN** each stays within what was left at its own last check, so together they can exceed the budget of the work item, but none exceeds its own by more than one call
