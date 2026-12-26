# run-trace Specification

## Purpose

Lets operators and auditors see what an agent did in a run, why it was stopped and what it cost, without reading logs, and lets operators repeat a run without consequences for its work item.

## Requirements

### Requirement: Runs can be found

The system SHALL list runs over all work, newest first and in pages, with role, agent version, stage, repository, status, start, duration and cost, and SHALL filter them by role, status, repository and purpose. The purpose is work, evaluation, proposal of a scope, or replay.

#### Scenario: Failed runs of a role

- **WHEN** an operator filters by the role `coder` and the status failed
- **THEN** only such runs are listed, of every project

#### Scenario: Runs start while a person pages

- **WHEN** new runs start between two pages
- **THEN** the second page neither repeats nor leaves out a run of the first list

#### Scenario: From the work item

- **WHEN** an operator or auditor looks at the runs of a work item
- **THEN** each leads to its trace

### Requirement: Runs show their steps

The system SHALL list the steps of each attempt of a run in order, with the time since the start of the attempt, the kind (context, model, tool, policy or artifact) and the outcome. A denied tool call and a network request that was refused SHALL be steps of the kind policy.

#### Scenario: Run in progress

- **WHEN** an agent finishes a step while a person watches the run
- **THEN** the step appears without a reload, and the selected step stays selected

#### Scenario: Second attempt

- **WHEN** a run needed two attempts
- **THEN** the steps of both are available and kept apart, and it is shown how the first one ended

#### Scenario: Refused network request

- **WHEN** a command of an agent asked for a host that its sandbox may not reach
- **THEN** a policy step names the host, the port and the reason, and the tool call that caused it if that is known

#### Scenario: Shortened conversation

- **WHEN** a conversation was shortened during an attempt
- **THEN** the model step says so

#### Scenario: Attempt of a call not recorded

- **WHEN** a run from before this capability had several attempts, and nothing says to which one a model call belonged
- **THEN** the call is listed apart, and it is stated that its attempt is not known

### Requirement: Steps can be inspected

The system SHALL show for each step its input and result, its cost if it called a model, and the policy decision if it called a tool. If content is missing, it SHALL say why.

#### Scenario: Denied call

- **WHEN** a person selects a tool call that policy denied
- **THEN** the tool, its arguments and the reason, which names the rule, are shown

#### Scenario: Large output

- **WHEN** the result of a step is too long to show
- **THEN** the beginning is shown, and it is stated that the rest was left out

#### Scenario: Transcript expired

- **WHEN** a person selects a step of a run whose transcript was deleted
- **THEN** its times, sizes, cost and decision are shown, and it is stated that the content was deleted

#### Scenario: Result not sent to the model yet

- **WHEN** a person selects a tool call whose result has not been part of an answered model call
- **THEN** its outcome and size are shown, and it is stated that the content is not recorded

#### Scenario: Content with markup

- **WHEN** a tool result contains HTML or a link
- **THEN** it is shown as text

### Requirement: Runs show their totals

The system SHALL show duration, tokens in and out, the share of the input that came from the cache, cost against the budget of the run, the number of model calls and tool calls, and how many calls were denied.

#### Scenario: Two attempts

- **WHEN** a run needed two attempts
- **THEN** its cost, calls and duration include both, and the time between them does not count

#### Scenario: Model without a price

- **WHEN** a call of the run used a model that had no price
- **THEN** the cost is shown as a lower bound

#### Scenario: Run without a work item

- **WHEN** the run belongs to an evaluation or is a replay
- **THEN** its totals and budget are shown in the same way

### Requirement: Traces can be downloaded

The system SHALL export the complete trace of a run in a documented, machine-readable format, which names its version. The export SHALL hold the recorded content of model calls unchanged, so that its hash can be checked, and SHALL name what a run produced by hash without its content.

#### Scenario: Secret in a tool result

- **WHEN** a step contained a credential that was redacted
- **THEN** the export contains the redacted text only

#### Scenario: Secret in the change

- **WHEN** the change of a run holds the real value of a credential that was redacted for the model
- **THEN** the export does not contain that value

#### Scenario: Hash checked

- **WHEN** somebody computes the SHA-256 of the content of a model call in the export
- **THEN** it is the one in the journal

#### Scenario: Content expired

- **WHEN** the transcript of the run was deleted
- **THEN** the export holds the steps without their content, and says that it is missing

### Requirement: Only operators and auditors read traces

The system SHALL let only operators and auditors list runs and read traces. It SHALL record who read the content of a step or an export as it does for transcripts, and SHALL NOT return that content if it cannot record this. The list of steps holds no content, and reading it is not recorded.

#### Scenario: Requester

- **WHEN** a requester asks for a trace, also of their own work item
- **THEN** the request is refused, and the portal offers no link to it

#### Scenario: Step opened

- **WHEN** an auditor opens a step
- **THEN** the journal holds the run, the time and the name of the auditor

#### Scenario: Run watched

- **WHEN** a person watches a run for an hour without opening a step
- **THEN** the journal holds no entry about it

### Requirement: Runs can be replayed

The system SHALL let an operator start a replay of a run of a work item that has ended, with the same task, earlier reports, agent version and starting changes, in a sandbox of its own, and SHALL NOT let its result reach the work item. A replay calls the model again and SHALL have the budget of the run that it repeats. Before it starts, its highest expected cost SHALL be shown.

#### Scenario: Replay of a finished run

- **WHEN** a person replays a run whose work item is done
- **THEN** a separate trace is recorded, which names the run that it repeats, and the work item and its cost stay the same

#### Scenario: Work went on since

- **WHEN** later stages changed the code and wrote reports after the run
- **THEN** the replay starts from the changes and reports that existed when the run was requested

#### Scenario: Starting state unknown

- **WHEN** it is not recorded from which commit the run started
- **THEN** no replay is offered, and the reason is shown

#### Scenario: Run that proposed a scope or repeats another

- **WHEN** a person asks to replay a run that has not ended, that was no work on a work item, or that is a replay itself
- **THEN** the request is refused with the reason

#### Scenario: Asked twice

- **WHEN** a replay of the same run is still waiting or running
- **THEN** a second one is refused, and the first one is named

#### Scenario: Replay stopped

- **WHEN** an operator stops a replay
- **THEN** its agent gets no further model call, its sandbox is removed, and its trace stays readable

#### Scenario: Figures of agents

- **WHEN** a replay ends, however it ends
- **THEN** no canary, cost of an agent version, evaluation or delivery figure counts it

#### Scenario: Who replayed

- **WHEN** an operator starts or stops a replay
- **THEN** the journal holds their name, the replay and the run that it repeats

#### Scenario: Transcript of a replay

- **WHEN** the configured time for transcripts has passed since a replay ended
- **THEN** its transcript is deleted
