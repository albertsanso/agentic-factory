# Spec Delta

## Purpose

Lets people see what an agent did in a run, why it was stopped and what it cost, without reading logs.

## ADDED Requirements

### Requirement: Runs show their steps

The system SHALL list the steps of each attempt of a run in order, with the time since its start, the kind (context, model, tool, policy or artifact) and the outcome.

#### Scenario: Run in progress

- **WHEN** an agent finishes a step while a person watches the run
- **THEN** the step appears without a reload

#### Scenario: Second attempt

- **WHEN** a run needed two attempts
- **THEN** the steps of both are available and kept apart

### Requirement: Steps can be inspected

The system SHALL show for each step its input and result, its cost if it called a model, and the policy decision if it called a tool.

#### Scenario: Denied call

- **WHEN** a person selects a tool call that policy denied
- **THEN** the tool, its arguments, the rule and the reason are shown

#### Scenario: Large output

- **WHEN** the result of a step is too long to show
- **THEN** the beginning is shown, and it is stated that the rest was left out

### Requirement: Runs show their totals

The system SHALL show duration, tokens in and out, cost against the budget of the run, the number of model calls and tool calls, and how many calls were denied.

#### Scenario: Two attempts

- **WHEN** a run needed two attempts
- **THEN** its cost includes both

### Requirement: Traces can be downloaded

The system SHALL export the complete trace of a run in a documented, machine-readable format.

#### Scenario: Secret in a tool result

- **WHEN** a step contained a credential that was redacted
- **THEN** the export contains the redacted text only

### Requirement: Runs can be replayed

The system SHALL start a replay with the same task, agent version and starting changes in a sandbox of its own, and SHALL NOT let its result reach the work item.

#### Scenario: Replay of a finished run

- **WHEN** a person replays a run whose work item is done
- **THEN** a separate trace is recorded, and the work item and its cost stay the same
