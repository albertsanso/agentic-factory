# Spec Delta

## MODIFIED Requirements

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
