# task-planning Specification

## Purpose

Allows work that is too large for a single agent run, and shortens it by running independent parts at the same time.

## Requirements

### Requirement: Work is split into tasks

In a workflow with a planning stage, the system SHALL have an agent split the work into tasks before code is written. Each task SHALL say what to do, which tasks it depends on and which acceptance criteria it serves. What the planning agent changes in its sandbox SHALL be discarded.

#### Scenario: Larger work

- **WHEN** the requester approved a specification that has independent parts
- **THEN** a plan with several tasks and their dependencies is stored, and the tasks start without another approval

#### Scenario: Small work

- **WHEN** the work is not worth splitting
- **THEN** the plan has one task, which runs like a stage without a plan

#### Scenario: Planner has a question

- **WHEN** the planning agent cannot plan without an answer
- **THEN** the work item is blocked with the question, and no task starts

### Requirement: Invalid plans are refused

The system SHALL refuse a plan without tasks, with more than 12, with a repeated or unknown task ID, with a circle of dependencies, or that leaves out an acceptance criterion of the approved specification. It SHALL start none of its tasks.

#### Scenario: Circle of dependencies

- **WHEN** two tasks of a plan depend on each other
- **THEN** the planning run fails with that reason, the work item is blocked, and a retry plans again

#### Scenario: Criterion left out

- **WHEN** no task serves one of the approved acceptance criteria
- **THEN** the planning run fails, and the reason names the criterion

### Requirement: Tasks run in the order of their dependencies

The system SHALL start a task once the changes of all tasks that it depends on are part of the combined change, and SHALL run independent tasks at the same time in separate sandboxes, up to the limit of the workflow.

#### Scenario: Independent tasks

- **WHEN** two tasks do not depend on each other and the limit allows both
- **THEN** they run at the same time in separate sandboxes

#### Scenario: Dependent task

- **WHEN** a task depends on another one
- **THEN** it starts only after that one is merged, and its sandbox contains the changes of that one

#### Scenario: More tasks than the limit

- **WHEN** four independent tasks are ready and the limit is three
- **THEN** three run, and the fourth starts when one of them has been merged or is blocked

#### Scenario: Same starting commit

- **WHEN** the default branch of the repository moves while tasks run
- **THEN** all tasks of the plan still start from the commit that was planned on

### Requirement: Agents know their task

The system SHALL give the agent of a task the intent, the approved specification, its own task, and the titles of the other tasks as work that is not its own.

#### Scenario: Instructions of a task

- **WHEN** the run of one of three tasks starts
- **THEN** its instructions hold this task in full, and name the other two and whether their changes are already there

### Requirement: Changes are brought together

The system SHALL merge the changes of each finished task into one combined change of the work item, one task at a time. Later stages, checks, gates and the pull request SHALL see only the combined change.

#### Scenario: Tasks that change different places

- **WHEN** two tasks that ran at the same time changed different lines or files
- **THEN** the combined change holds both, and no agent runs to merge them

#### Scenario: Conflicting tasks

- **WHEN** two tasks change the same lines
- **THEN** an agent gets the conflict in a sandbox and resolves it, and the combined change goes on to be tested

#### Scenario: Conflict left in the files

- **WHEN** the agent ends with conflict markers left in what it was to resolve
- **THEN** its run fails, and nothing is merged

#### Scenario: Delivered result

- **WHEN** all tasks are merged and all later stages passed
- **THEN** one pull request holds the change of all tasks

### Requirement: The result is verified as a whole

The system SHALL start the stage after the tasks only when every task is merged. Defects and feedback from later on SHALL return to one agent that works on the combined change, and SHALL NOT start the plan or its tasks again.

#### Scenario: Defect in the combined change

- **WHEN** the Tester finds that two tasks do not work together
- **THEN** one Coder run gets the findings and the combined change, and no task runs again

#### Scenario: Feedback of the pull request

- **WHEN** a check of the pull request fails
- **THEN** one Coder run gets the feedback, and neither the Planner nor a task runs

### Requirement: One failure does not waste the rest

The system SHALL let tasks that do not depend on a blocked one go on, and SHALL block the work item only when no task runs or can start. It SHALL keep the changes of merged tasks.

#### Scenario: Other tasks go on

- **WHEN** one of three independent tasks is blocked while two run
- **THEN** the two finish and are merged, and then the work item is blocked

#### Scenario: Several blocked tasks

- **WHEN** two tasks are blocked for different reasons
- **THEN** the reason of the block names both tasks, each with its reason

#### Scenario: Blocked task

- **WHEN** one of three tasks is blocked and later resumed
- **THEN** the finished tasks do not run again

### Requirement: Tasks are visible

The system SHALL show the tasks of a work item with their dependencies, their state and their runs to everybody who may read the work item.

#### Scenario: During the work

- **WHEN** a person reads the tasks while some run
- **THEN** each is shown as waiting, running, merging, blocked with its reason, or done

#### Scenario: Work without a plan

- **WHEN** a person reads the tasks of a work item whose workflow has no planning stage
- **THEN** the answer is an empty list
