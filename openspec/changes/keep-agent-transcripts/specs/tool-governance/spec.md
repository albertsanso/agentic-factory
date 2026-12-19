# Spec Delta

## MODIFIED Requirements

### Requirement: Every call is recorded

The system SHALL record each call with its run, attempt, tool, decision and reason, duration, outcome, and the sizes and hashes of its arguments and result, and SHALL NOT record the content of arguments or results. The content of arguments and results SHALL be kept beyond the attempt only in the transcript of the attempt, under the access rules of transcripts, and only as far as they were part of a model call that was answered.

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

- **WHEN** an operator or auditor looks for a tool call whose result was sent to the model in a call that was answered
- **THEN** the transcript of the attempt holds its arguments and result under the ID of the call, and the record of the call still holds no content

#### Scenario: Result that never reached the model

- **WHEN** the worker dies after a tool call and before the next model call is answered
- **THEN** the record of the call has the size and hash of the result, and no content of the result is stored in the transcript
