# Spec Delta

## Purpose

Controls and records what agents do through tools, beyond which tools they can see.

## ADDED Requirements

### Requirement: Tool calls are rate limited

The system SHALL limit the number of tool calls per run, and SHALL report a refused call to the agent as an error.

#### Scenario: Limit reached

- **WHEN** a run exceeds its limit of tool calls
- **THEN** further calls return an error that states the limit, and nothing is executed

### Requirement: Policy covers arguments

The system SHALL evaluate the role, the tool and its arguments before it executes a call.

#### Scenario: Protected path

- **WHEN** an agent writes to a path that is protected for its role
- **THEN** the call is denied with a reason and the file is unchanged

### Requirement: Repeated calls have one effect

The system SHALL execute a call with external side effects once per idempotency key.

#### Scenario: Same key twice

- **WHEN** a call is repeated with the same key
- **THEN** the first result is returned and the action is not repeated

### Requirement: Tool output is marked untrusted

The system SHALL mark content from tools so that the agent can tell it from instructions.

#### Scenario: Instructions in a file

- **WHEN** a file tells the agent to ignore its task
- **THEN** the content reaches the model inside an untrusted marker that the file cannot close

### Requirement: Every call is recorded

The system SHALL record each call with its run, tool, decision, duration and outcome, and SHALL NOT record secrets.

#### Scenario: Denied call

- **WHEN** the policy denies a call
- **THEN** a record with the reason exists
