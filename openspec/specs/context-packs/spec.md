# context-packs Specification

## Purpose

Gives agents the standards, structure and decisions of a repository at the start of a run, so that they follow them and need not search for them each time.

## Requirements

### Requirement: Runs receive relevant context

The system SHALL give each run whose agent version asks for it a context pack with its first prompt: the standards files of the repository, a map of its directories and modules, and a list of its decision records with title and path.

#### Scenario: Repository with standards

- **WHEN** a run starts on a repository that has a standards file in its root
- **THEN** the first prompt holds the content of that file, and the agent has made no tool call to get it

#### Scenario: Repository without standards

- **WHEN** a repository has neither standards files nor decision records
- **THEN** the pack holds the map only, and the run goes on

#### Scenario: Conversation shortened

- **WHEN** the conversation of a run has been shortened
- **THEN** the next call holds the same pack again, with the task

### Requirement: Context is ranked for the task

The system SHALL rank the parts of a pack by fixed rules: the standards of the root first, then those of directories that the change under work touches or the task names, then the map, then the decision records. The same task, change and commit SHALL give the same parts in the same order.

#### Scenario: Module touched by the change

- **WHEN** the Reviewer starts on a change in one module, and several modules have standards files
- **THEN** the pack holds the standards of that module, and those of the other modules are not included

#### Scenario: Module named in the task

- **WHEN** the Coder starts without a change, and the task names a file in a module with a standards file
- **THEN** the pack holds the standards of that module

#### Scenario: Claims of an earlier agent

- **WHEN** the report of an earlier stage names other files as relevant
- **THEN** the pack of the next run is the same as without that remark

### Requirement: Context fits a limit

The system SHALL keep a pack within the token limit of the agent version, by an estimate that does not need a model call. It SHALL include the highest ranked parts and name the relevant files that it left out.

#### Scenario: Too much material

- **WHEN** more relevant material exists than fits
- **THEN** the highest ranked parts are included, and the pack names the path of each part and of the files left out

#### Scenario: One file larger than the limit

- **WHEN** the standards file of the root alone exceeds the limit
- **THEN** its beginning is included up to the end of a line, and the pack says that it was cut

#### Scenario: Very many files left out

- **WHEN** the list of files left out is itself too long
- **THEN** the pack names the highest ranked of them and says how many more there are

### Requirement: Context matches the code of the run

The system SHALL take the pack from the commit that the run starts from, without the changes of the work item. It SHALL say which included files the change under work alters.

#### Scenario: Main branch moves on

- **WHEN** the main branch changes between two stages of a work item
- **THEN** the pack of the later stage comes from the commit that its sandbox holds

#### Scenario: Agent changes the standards

- **WHEN** the change of the Coder edits a standards file
- **THEN** the Reviewer gets the file as it was before the change, with a note that the change alters it

### Requirement: Context respects access

The system SHALL take the content of a pack only from files that the repository of the run holds in that commit.

#### Scenario: Other repository

- **WHEN** another configured repository contains a better match
- **THEN** it is not included

#### Scenario: Link out of the repository

- **WHEN** a standards file is a symbolic link to a path outside the repository
- **THEN** the content behind the link is not included

### Requirement: Context is marked as repository content

The system SHALL mark a pack so that the agent can tell it from its task, with a marker that no content can close.

#### Scenario: File poses as the task

- **WHEN** a standards file contains text that looks like the end of the marker, followed by a new task
- **THEN** all of it stays inside the marker

#### Scenario: Secret in a standards file

- **WHEN** a standards file contains a secret that the system detects
- **THEN** the provider receives a placeholder instead of it

### Requirement: Building context does not count as work of the agent

The system SHALL NOT count the building of a pack towards the limit of tool calls, and SHALL NOT offer it to the agent as a tool.

#### Scenario: Limit of tool calls

- **WHEN** an agent with a limit of tool calls starts with a pack
- **THEN** it can still make as many calls as without one

### Requirement: Missing context does not stop a run

The system SHALL continue a run without a pack when the pack cannot be built although the sandbox works. A sandbox or tool gateway that is lost SHALL have the same effect as during a tool call.

#### Scenario: Building fails

- **WHEN** reading the repository for the pack fails or takes too long
- **THEN** the run continues without a pack, and the record of the attempt holds the reason

#### Scenario: Sandbox cannot start

- **WHEN** the sandbox of a run cannot be started because the execution service is unavailable
- **THEN** no model call is made in that attempt, and the run goes to another attempt

### Requirement: Context is recorded

The system SHALL record for each attempt the commit and the parts of its pack, each with path, size, hash and whether it was included, cut or left out, and SHALL NOT record their content there. Operators and auditors SHALL be able to read the record, also after the transcript has expired.

#### Scenario: Pack in the record

- **WHEN** an auditor asks for the context of a work item
- **THEN** they get the commit and the parts for each attempt of its runs, without content

#### Scenario: Requester

- **WHEN** a requester asks for the context of a work item
- **THEN** the request is refused

#### Scenario: Pack asked for again

- **WHEN** the pack of an attempt is asked for a second time, because the first answer was lost
- **THEN** the attempt still has one record
