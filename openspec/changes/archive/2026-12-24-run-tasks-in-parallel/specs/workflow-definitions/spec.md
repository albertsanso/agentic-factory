# Spec Delta

## ADDED Requirements

### Requirement: A stage can run the tasks of a plan

A definition SHALL be able to say that a stage runs the tasks of the plan from the stage before it, and how many of them at most at the same time.

#### Scenario: Limit of a definition

- **WHEN** a stage runs tasks with a limit of 2
- **THEN** no more than two tasks of one work item run at the same time

#### Scenario: Definition without tasks

- **WHEN** a definition has no stage with tasks
- **THEN** its stages run one after the other with one agent each, as before

### Requirement: Stages with tasks are validated

The system SHALL NOT start with a definition in which a planning stage and a stage with tasks do not follow each other directly, either occurs twice, the stage with tasks is the last one, the limit is not from 1 to 8, or a stage or feedback from after the plan returns to the planning stage or before it. It SHALL name the file and the stage.

#### Scenario: Tasks without a plan

- **WHEN** the stage before one with tasks does not write a plan
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Nothing verifies the tasks

- **WHEN** the stage with tasks is the last one
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Return to the plan

- **WHEN** a later stage returns defects to the planning stage, or `feedback-to` names it or is left out
- **THEN** the definition is rejected with the file and the setting

### Requirement: A workflow with planning is shipped

The system SHALL ship a workflow `planned` in which a Planner splits the approved specification, tasks are implemented in parallel, and the combined change is tested, reviewed and approved as in `simple`. It SHALL NOT be used unless an installation or a project chooses it.

#### Scenario: Upgrade

- **WHEN** an installation is upgraded and nobody chooses the workflow
- **THEN** new work follows the same workflow as before, without a Planner

#### Scenario: Chosen by a project

- **WHEN** a project chooses `planned@1.0.0`
- **THEN** its new work is planned, and work that has started keeps its workflow
