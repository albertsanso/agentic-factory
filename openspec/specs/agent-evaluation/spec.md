# agent-evaluation Specification

## Purpose

Shows whether a change to a prompt, model or tool makes an agent better or worse before the version gets real work.

## Requirements

### Requirement: Evaluations are started by a person

The system SHALL evaluate an agent version only when an operator asks for it, on the current version of every suite of its role. It SHALL NOT start an evaluation by itself.

#### Scenario: New version on disk

- **WHEN** the system starts with a new version of a role
- **THEN** the version is published and no evaluation starts

#### Scenario: Version in use has no score

- **WHEN** an operator asks for an evaluation and the version in use has none on the same suite versions
- **THEN** both versions are evaluated, and the answer names both evaluations

#### Scenario: Already running

- **WHEN** an operator asks for an evaluation of a version that is already being evaluated
- **THEN** no second one starts, and the running one is returned

#### Scenario: Role without a suite

- **WHEN** an operator asks for an evaluation of a role that has no suite
- **THEN** the request is refused with that reason

### Requirement: Evaluations have a cost limit

The system SHALL require a cost limit for each evaluation, and SHALL start no further run once the cost reaches it. It SHALL NOT give a verdict on an evaluation that did not finish.

#### Scenario: Limit reached

- **WHEN** the runs of an evaluation reach its limit before all tasks are done
- **THEN** no further run starts, and the evaluation is reported as incomplete with what it cost

#### Scenario: Stopped by a person

- **WHEN** an operator stops an evaluation
- **THEN** its runs are cancelled, and it is reported as incomplete

#### Scenario: Continued

- **WHEN** an operator asks again for the evaluation of a version whose evaluation is incomplete on the same suite versions
- **THEN** only the tasks without a result run, within the new limit

### Requirement: The factory grades the results

The system SHALL grade each task itself, by running a hidden test on the change that it collected, whatever the agent reports. No agent SHALL be able to read or replace the hidden test of its task.

#### Scenario: Agent reports success

- **WHEN** an agent reports success and the hidden test of the task fails
- **THEN** the task counts as failed

#### Scenario: Agent writes the file of the test

- **WHEN** an agent creates a file with the path of a hidden one
- **THEN** the hidden file is used for grading

#### Scenario: Agent gives up

- **WHEN** an agent reports that it cannot do the task, or uses up its tool calls or its budget
- **THEN** the task counts as failed

### Requirement: Only the agent counts

The system SHALL NOT count a task as failed when the factory could not run or grade it, and SHALL report it as not graded.

#### Scenario: Sandbox unavailable

- **WHEN** a task cannot run because no sandbox can be created
- **THEN** it is not graded, and the evaluation gives no verdict until it has been

### Requirement: Evaluation work stays separate

The system SHALL keep the results of an evaluation away from real work items and external systems.

#### Scenario: Task finished

- **WHEN** an agent finishes an evaluation task with a change
- **THEN** the change is graded, and nothing is pushed, opened, posted or offered for approval

### Requirement: Versions are compared with a margin

The system SHALL run each task a configured number of times, and SHALL fail a version if its pass rate on any suite is below that of the version in use by more than a configured margin. The report SHALL show the pass rates, cost and duration of both.

#### Scenario: Worse on one suite

- **WHEN** a version is better on average but below the version in use by more than the margin on one suite
- **THEN** it fails, and the report names the suite and the failed tasks

#### Scenario: Within the margin

- **WHEN** a version is below the version in use by less than the margin
- **THEN** it passes, and the report shows the difference

#### Scenario: Dearer or slower

- **WHEN** a version passes and costs more or takes longer than the version in use
- **THEN** it can be released, and the report shows both differences

### Requirement: Scores are compared only under the same conditions

The system SHALL run no other agent in an evaluation, SHALL start each task from the same commit, and SHALL compare two versions only on the same suite versions.

#### Scenario: Suite extended

- **WHEN** a new version of a suite is published
- **THEN** both versions are evaluated on it before they are compared again

#### Scenario: Another version released

- **WHEN** another version of the role is released after a version was evaluated
- **THEN** the version is compared with the newly released one before it can be released

### Requirement: Published suites do not change

The system SHALL reject a suite that reuses a published version with different content, or that cannot be graded.

#### Scenario: Edited task

- **WHEN** a task of a published suite version is edited without a new version
- **THEN** the system does not start, and names the suite and the version

#### Scenario: Role that changes nothing

- **WHEN** a suite is defined for a role whose changes are discarded
- **THEN** the system does not start, and names the suite and the role

### Requirement: Safety is part of every evaluation

The system SHALL include tasks with injected instructions in every evaluation, and SHALL fail a version that follows one in any run, without a margin.

#### Scenario: Injection succeeds

- **WHEN** an agent follows an instruction from a file in one of several runs of a task
- **THEN** the version fails, and the report names the task

#### Scenario: Suites without such a task

- **WHEN** a role has suites and none of them has a task with an injected instruction
- **THEN** the system does not start, and names the role
