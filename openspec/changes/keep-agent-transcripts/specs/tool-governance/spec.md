# Spec Delta

## MODIFIED Requirements

### Requirement: Every call is recorded

The system SHALL record each call with its run, attempt, tool, decision and reason, duration, outcome, and the sizes and hashes of its arguments and result, and SHALL NOT record the content of arguments or results. The content of arguments and results SHALL be stored only in the transcript of the attempt, under the access rules of transcripts.

#### Scenario: Denied call

- **WHEN** the policy denies a call
- **THEN** a record with the reason exists

#### Scenario: File content written

- **WHEN** an agent writes a file
- **THEN** the record holds the size and hash of the arguments, not the content of the file

#### Scenario: Outcome never reported

- **WHEN** an attempt ends with a call that was admitted but whose outcome was never reported
- **THEN** the call is recorded with the outcome `unknown`

#### Scenario: Outcome reported twice

- **WHEN** the outcome of a call is reported more than once
- **THEN** the call is recorded once

#### Scenario: Content in the transcript

- **WHEN** a person who may read transcripts looks at a tool call of an attempt
- **THEN** its arguments and result are found in the attempt's transcript, and the record of the call still holds no content
