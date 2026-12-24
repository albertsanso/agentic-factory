# Spec Delta

## ADDED Requirements

### Requirement: The page of a work item shows its tasks

The portal SHALL show the tasks of a work item in the order of the plan, each with its state, what it waits for, its criteria and its runs. It SHALL show no such section for work without a plan.

#### Scenario: Tasks in progress

- **WHEN** a person opens a work item with tasks that wait, run and are done
- **THEN** each state is shown in words, and a waiting task names the tasks it waits for

#### Scenario: Blocked task before the work item is blocked

- **WHEN** one task is blocked while others still run
- **THEN** the page shows the task as blocked with its reason, and says that the work can be answered once the others have ended

#### Scenario: Plan cannot be loaded

- **WHEN** the tasks cannot be loaded
- **THEN** the section says so, and the rest of the page is shown
