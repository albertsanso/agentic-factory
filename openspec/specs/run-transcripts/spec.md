# run-transcripts Specification

## Purpose

Lets operators and auditors read what an agent and the model said in each attempt of a run, without keeping that content longer or showing it more widely than needed.

## Requirements

### Requirement: Model calls are recorded as they happen

The system SHALL record the content of each model call that the provider answered as soon as the call ends: the turns that are new since the last answer of the model, and the answer. The first call of an attempt SHALL also hold the system prompt.

#### Scenario: Worker dies mid-attempt

- **WHEN** the worker of an attempt dies after some model calls were answered
- **THEN** the transcript holds every call that was answered

#### Scenario: Call reported twice

- **WHEN** a model call is reported more than once
- **THEN** the transcript holds it once

#### Scenario: Answer that the agent could not use

- **WHEN** an answer is cut off, declined or breaks the required format
- **THEN** the transcript holds what was received of it, and how it ended

#### Scenario: Answer breaks off

- **WHEN** the connection fails after the provider started to answer
- **THEN** the transcript holds the new turns of the call and says that no complete answer arrived

#### Scenario: Call without an answer

- **WHEN** the provider rejects a call and a later call of the attempt sends the same turns
- **THEN** the transcript holds these turns with the later call

### Requirement: Transcripts are ordered by attempt

The system SHALL keep the attempts of a run apart, and SHALL return the calls of an attempt in the order of the conversation, each with the position of its first new turn.

#### Scenario: Second attempt

- **WHEN** a run needed two attempts
- **THEN** each has a transcript of its own, also if calls of the first are reported after the second has started

#### Scenario: Turns sent again

- **WHEN** an answer was cut off and the next call sends the same tool results again
- **THEN** the positions show which turns the two calls have in common

#### Scenario: Missing call

- **WHEN** a call was lost because the LLM gateway stopped before it could report it, and a later call of the attempt was recorded
- **THEN** a reader can tell from the positions that turns are missing

### Requirement: Transcripts show the reasoning of the model

The system SHALL record the summary of its reasoning that the model gives with an answer.

#### Scenario: Model thinks before a tool call

- **WHEN** the model returns a summary of its reasoning and a tool call
- **THEN** the transcript holds both

#### Scenario: No reasoning

- **WHEN** an answer holds no summary of the reasoning
- **THEN** the call is recorded without one

### Requirement: Transcripts hold no detected secrets

The system SHALL record prompts and tool results as they were sent to the model, after redaction. In the recorded copy of an answer it SHALL also replace the secrets, and the personal data of the kinds switched on, that it detects. This SHALL NOT change the answer that the agent gets.

#### Scenario: Redacted secret

- **WHEN** a secret was redacted from a tool result
- **THEN** the transcript holds the placeholder, also in the arguments of tool calls that use it

#### Scenario: Model wrote a secret itself

- **WHEN** the model writes a value that looks like a secret into a tool call
- **THEN** the transcript names the kind of secret instead of the value, and the tool gets the value

#### Scenario: Value recognised late

- **WHEN** a value was sent to the model because nothing marked it as a secret, and a later tool result shows that it is one
- **THEN** the transcript holds it in the earlier turn as it was sent, and a placeholder from then on

### Requirement: Recording does not interrupt work

The system SHALL pass an answer to the agent without waiting for its content to be recorded. Content that cannot be recorded SHALL NOT keep the usage of any call from being recorded.

#### Scenario: Content too large

- **WHEN** the content of a call exceeds the size limit
- **THEN** the usage is recorded, and the transcript shows the call with the reason why its content is missing

#### Scenario: Control plane unreachable

- **WHEN** the control plane is unreachable while an agent works
- **THEN** the content is recorded when the control plane is back

#### Scenario: Null character in a tool result

- **WHEN** a tool result contains a null character
- **THEN** the call is recorded with it

### Requirement: Only operators and auditors read transcripts

The system SHALL let only operators and auditors read transcripts, and SHALL NOT write their content to logs, traces or events.

#### Scenario: Requester

- **WHEN** a requester asks for a transcript, also of their own work item
- **THEN** the request is refused

#### Scenario: Auditor

- **WHEN** an auditor asks for a transcript
- **THEN** it is returned

#### Scenario: Process asks

- **WHEN** an agent worker or a gateway asks for a transcript
- **THEN** the request is refused

### Requirement: Transcripts expire

The system SHALL delete the transcripts of a work item a configured time after it is done or cancelled, 90 days by default. The usage and cost of its runs SHALL stay.

#### Scenario: Retention passed

- **WHEN** the configured time has passed since a work item ended
- **THEN** its transcripts can no longer be read, and its cost is reported as before

#### Scenario: Work item still open

- **WHEN** a work item has not ended, also if it is blocked or paused
- **THEN** its transcripts are kept, however old

#### Scenario: Late report

- **WHEN** a call of a cancelled run is reported after its work item ended
- **THEN** its content is deleted with the rest, counted from the end of the work item

#### Scenario: Invalid retention

- **WHEN** the configured time is not above zero
- **THEN** the control plane refuses to start and names the setting

### Requirement: Transcripts show shortenings

The system SHALL record in the transcript when a conversation was shortened, with the summary and the position before which it replaces all turns. The replaced turns SHALL stay in the transcript, and positions SHALL continue as if nothing had been replaced.

#### Scenario: Conversation shortened

- **WHEN** a conversation was shortened during an attempt
- **THEN** an entry holds the summary and the position before which it replaces the turns

#### Scenario: Replaced turns

- **WHEN** turns were replaced by a summary
- **THEN** the entries that hold them can be read as before

#### Scenario: Calls after a shortening

- **WHEN** the agent goes on after a shortening
- **THEN** the positions of the following entries continue after that of the summary, without a gap or a restart

#### Scenario: No summary

- **WHEN** the model was asked for a summary and gave none
- **THEN** an entry says so, and the entry of the next call shows the same new turns again

#### Scenario: Secret in the summary

- **WHEN** the summary contains a value that is detected as a secret
- **THEN** the transcript holds a placeholder in its place
