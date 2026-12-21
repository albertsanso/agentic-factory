# Spec Delta

## ADDED Requirements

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
