# tool-governance Specification

## Purpose

Controls and records what agents do through tools, beyond which tools they can see.

## Requirements

### Requirement: Tool calls are rate limited

The system SHALL limit the number of tool calls per run attempt, by a limit that is part of each role's configuration, and SHALL report a refused call to the agent as an error. Denied calls count towards the limit.

#### Scenario: Limit reached

- **WHEN** a run attempt exceeds its limit of tool calls
- **THEN** further calls return an error that states the limit, and nothing is executed

#### Scenario: New attempt

- **WHEN** an attempt that reached its limit fails and the run starts another attempt
- **THEN** the new attempt may make calls up to the limit again

### Requirement: Policy covers arguments

The system SHALL evaluate the role, the tool and its arguments before it executes a call, by rules that are part of each role's configuration. A rule on an argument that is a list or an object SHALL apply to every value within it. A rule that names an unknown tool, or an unknown argument of a built-in tool, SHALL stop the system from starting.

#### Scenario: Argument matches a rule

- **WHEN** an agent calls a tool with an argument that a rule of its role denies
- **THEN** the call is denied with a reason that names the rule, and nothing is executed

#### Scenario: Path written in another form

- **WHEN** a rule denies a path and an agent passes the same path with `./` or `..` segments
- **THEN** the call is denied

#### Scenario: Value inside a list

- **WHEN** a rule denies a value and an agent passes it as one entry of a list, or inside an object
- **THEN** the call is denied

#### Scenario: No rules

- **WHEN** a role has no argument rules
- **THEN** its calls are decided by its list of tools and its limit only

### Requirement: Repeated calls have one effect

The system SHALL execute a call at most once per idempotency key within a run attempt. The key is the ID that the model gave the call.

#### Scenario: Same key twice

- **WHEN** a finished call is repeated with the same key
- **THEN** the first result is returned, the action is not repeated, and the repeat does not count towards the limit

#### Scenario: Outcome unknown

- **WHEN** a call is repeated with the key of a call that was admitted but whose outcome was never reported
- **THEN** the agent gets an error saying that the outcome is unknown, and the action is not repeated

#### Scenario: No key

- **WHEN** a call arrives without a key
- **THEN** it is executed, counted and recorded, and never returned to a later call

### Requirement: Calls wait for the control plane

The system SHALL execute a call only after it has been admitted and counted by the control plane.

#### Scenario: Control plane unreachable

- **WHEN** the control plane cannot be reached to admit a call
- **THEN** nothing is executed, and the worker reports no result, as when it loses the tools during its work: the run goes to another attempt

### Requirement: Tool output is marked untrusted

The system SHALL mark content from tools so that the agent can tell it from instructions.

#### Scenario: Instructions in a file

- **WHEN** a file tells the agent to ignore its task
- **THEN** the content reaches the model inside an untrusted marker that the file cannot close

#### Scenario: Output tries to close the marker

- **WHEN** a command prints text that looks like the end of a marker
- **THEN** the marker of that call does not end there, because its closing tag holds a random value the output cannot know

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
