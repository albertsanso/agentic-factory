# Spec Delta

## Purpose

Lets reviewers and auditors read what an agent and the model said in each attempt of a run, without keeping that content longer or showing it more widely than its work item allows.

## ADDED Requirements

### Requirement: Model calls are recorded as they happen

The system SHALL store each model call of an attempt, with the turns that are new since the previous call and the answer, as soon as the call ends, so that the transcript of an attempt is the ordered series of its calls.

#### Scenario: Worker dies mid-attempt

- **WHEN** the worker of an attempt dies after some model calls have ended
- **THEN** the transcript holds every call that ended, in order

#### Scenario: Call reported twice

- **WHEN** a model call is reported more than once
- **THEN** the transcript holds it once

#### Scenario: Compaction

- **WHEN** the conversation of an attempt is shortened before a model call
- **THEN** the transcript holds an entry that names the earlier turns that were replaced, and keeps those turns

### Requirement: Transcripts hold what was sent

The system SHALL store the content of a model call as it was sent to the model and received from it, after redaction.

#### Scenario: Redacted secret

- **WHEN** a secret was redacted from a model call
- **THEN** the transcript holds the redacted text only

### Requirement: Only permitted people read transcripts

The system SHALL let only people who may see the work item's repository, and auditors, read its transcripts.

#### Scenario: No access to the repository

- **WHEN** a person who may not see the work item's repository, and is no auditor, asks for a transcript
- **THEN** the request is refused

#### Scenario: Auditor

- **WHEN** an auditor asks for a transcript
- **THEN** it is returned

### Requirement: Transcripts expire

The system SHALL delete the transcripts of a work item a configured time after the work item ends.

#### Scenario: Retention passed

- **WHEN** the configured time has passed since a work item ended
- **THEN** its transcripts can no longer be read

#### Scenario: Work item still open

- **WHEN** a work item has not ended
- **THEN** its transcripts are kept, however old
