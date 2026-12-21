# conversation-compaction Specification

## Purpose

Keeps long agent conversations short enough that further steps stay affordable and the model works with what still matters.

## Requirements

### Requirement: Long conversations are shortened

The system SHALL replace the earlier turns of a conversation by a summary when the conversation reaches the configured size, without ending the run.

#### Scenario: Threshold reached

- **WHEN** a conversation reaches the configured size
- **THEN** the model gets a summary in place of the earlier turns from the next call on, and the run continues in the same sandbox

#### Scenario: Below the threshold

- **WHEN** a conversation stays below the configured size
- **THEN** it is sent in full

#### Scenario: Reached again

- **WHEN** a shortened conversation reaches the configured size again
- **THEN** it is shortened again, and the new summary covers the earlier one

### Requirement: The task survives

The system SHALL send the complete rules and task, word for word, with the first call after a shortening, before the model takes a further step.

#### Scenario: After shortening

- **WHEN** a conversation has been shortened
- **THEN** the next call contains the complete rules and task, and the model has made no tool call in between

#### Scenario: Shortened twice

- **WHEN** a conversation has been shortened a second time
- **THEN** the next call contains the complete rules and task again

### Requirement: Redaction holds across a shortening

The system SHALL keep the meaning of the placeholders of a conversation when it is shortened.

#### Scenario: Placeholder in the summary

- **WHEN** the model uses a placeholder in a tool call whose turn was replaced by a summary
- **THEN** the tool gets the value that the placeholder stood for before

#### Scenario: New secret after shortening

- **WHEN** a tool result after a shortening contains a secret that did not occur before
- **THEN** it gets a placeholder that the conversation has not used yet

### Requirement: A missing summary does not stop the run

The system SHALL continue with the full conversation when the model gives no summary, and SHALL NOT ask for one again in each of the following calls.

#### Scenario: No summary

- **WHEN** the model calls a tool or declines instead of writing the summary
- **THEN** nothing is replaced, no tool is run, and the run continues with the full conversation

#### Scenario: Calls after a failure

- **WHEN** a summary has failed and the conversation is still above the configured size
- **THEN** the system asks for a summary again only after ten further model calls

### Requirement: Shortening is paid for like other calls

The system SHALL record the usage and cost of writing a summary with its run, count it towards the budgets, and count the call towards the maximum number of model calls.

#### Scenario: Summary written

- **WHEN** a conversation has been shortened
- **THEN** the cost of the run includes the cost of the summary

#### Scenario: Summary failed

- **WHEN** the provider billed an attempt that gave no summary
- **THEN** the cost of the run includes it

### Requirement: The size is configurable

The system SHALL let the operator set the size in tokens at which conversations are shortened, 150,000 by default, and turn shortening off.

#### Scenario: Turned off

- **WHEN** the operator has turned shortening off
- **THEN** conversations are sent in full, however long

#### Scenario: Value that is not possible

- **WHEN** the size is below 50,000 tokens and shortening is not turned off
- **THEN** the LLM gateway refuses to start and names the setting

#### Scenario: Older worker

- **WHEN** an agent worker of a release without shortening asks for a model call
- **THEN** its conversation is sent in full
