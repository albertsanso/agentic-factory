# Spec Delta

## MODIFIED Requirements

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
