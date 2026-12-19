# artifact-store Specification

## Purpose

Gives stages and people a dependable record of what each run produced.

## Requirements

### Requirement: Outputs are stored as artifacts

The system SHALL store each output of a run as an immutable artifact with type, version and producing run.

#### Scenario: Second round

- **WHEN** a stage runs a second time for the same work item
- **THEN** a new version is stored and the first stays available

### Requirement: Artifacts follow a schema

The system SHALL validate structured artifacts against the schema of their type before the workflow continues.

#### Scenario: Invalid report

- **WHEN** an agent's report does not follow its schema
- **THEN** the agent gets a limited number of attempts to repair it, and then the work item is blocked

### Requirement: The content of a change set is fetched once per attempt

The system SHALL give a run grant a reference to its starting change set, not its content, and SHALL serve the content only to the tool gateway, for the attempt the run token belongs to.

#### Scenario: Later tool calls

- **WHEN** an agent calls a tool after its sandbox is open
- **THEN** the grant fetched for that call holds no change content

#### Scenario: Other attempt

- **WHEN** the tool gateway asks for the change set of an attempt other than the one its run token belongs to
- **THEN** the request is refused
