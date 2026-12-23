# Spec Delta

## RENAMED Requirements

- FROM: `### Requirement: New work uses the highest version`
- TO: `### Requirement: New work uses the released version`

## MODIFIED Requirements

### Requirement: Agents come from versioned configuration

The system SHALL read each agent definition, with its prompt, model, effort, tools, limit of tool calls and argument rules, from a configuration folder per role and version. A version is published when the system first starts with its folder.

#### Scenario: New prompt

- **WHEN** a folder with a new version of a role and a changed prompt is added, the system restarts and a person releases the version
- **THEN** work items that have not used that role yet get the new prompt, without a change to the platform

#### Scenario: Unchanged agents

- **WHEN** the system runs with the definitions that ship with it
- **THEN** the Coder and the Tester work with the prompts, tools and limits they had before versions existed

### Requirement: New work uses the released version

The system SHALL give a work item the released version of a role when it first runs that role. Each role has one released version. A role that has none when the system starts SHALL get the highest version among the definition folders as its released version; versions are compared by number, not as text.

#### Scenario: Several versions

- **WHEN** the folders define the versions 1.9.0 and 1.10.0 of a role that has no released version
- **THEN** 1.10.0 becomes the released version, and a work item that runs that role for the first time gets it

#### Scenario: Higher version published

- **WHEN** a higher version than the released one is added and the system restarts
- **THEN** work items that run that role for the first time still get the released version

#### Scenario: Return to an earlier version

- **WHEN** a person releases an earlier version again
- **THEN** work items that run that role for the first time get that version

#### Scenario: Folder of the released version removed

- **WHEN** the folder of the released version is removed and the system restarts
- **THEN** new work still gets that version until a person releases another one, as long as the role has another folder

#### Scenario: Role without a version

- **WHEN** a workflow definition names a role that has no version among the folders
- **THEN** the system does not start, and names the workflow and the role

### Requirement: Agents can ask for context

The system SHALL let an agent version set the token limit of the context pack that its runs start with. Without the setting, its runs SHALL get no pack.

#### Scenario: Version without the setting

- **WHEN** a work item continues with a version that was published before the setting existed
- **THEN** its runs start without a pack, as before

#### Scenario: New version

- **WHEN** a new version with the setting is released
- **THEN** work items that have not used that role yet get a pack within that limit

#### Scenario: Invalid limit

- **WHEN** a definition gives a limit that is not a whole number between 1,000 and 50,000
- **THEN** the system does not start and names the folder

## ADDED Requirements

### Requirement: People release versions

The system SHALL let an operator, and never an agent, release a published version without a restart, and SHALL record who did it, when and why. If the role has a suite, it SHALL refuse a version that has not passed its evaluation against the version in use.

#### Scenario: Passed

- **WHEN** an operator releases a version that passed its evaluation
- **THEN** new work gets it at once, and work items that already use the role keep their version

#### Scenario: Not passed

- **WHEN** an operator releases a version of a role that has a suite, and its evaluation failed, is incomplete or never ran
- **THEN** the release is refused with that reason, and new work keeps the version in use

#### Scenario: Released before

- **WHEN** an operator returns to a version that was released before
- **THEN** it is released without a new evaluation

#### Scenario: Another release came first

- **WHEN** two operators release different versions of a role, and the second was compared with the version that the first one replaced
- **THEN** the second release is refused with that reason

#### Scenario: Agent tries to release

- **WHEN** a request to release carries the identity of a run or an agent worker
- **THEN** it is refused and recorded

### Requirement: Roles without a suite can be released with a reason

The system SHALL let an operator release a version of a role that has no suite only with a stated reason, and SHALL show that version as not evaluated.

#### Scenario: Reason given

- **WHEN** an operator releases a version of a role without a suite and states a reason
- **THEN** new work gets it, and the record holds the reason and that the version was not evaluated

#### Scenario: No reason

- **WHEN** an operator releases a version of a role without a suite and states no reason
- **THEN** the release is refused, and new work keeps the version in use

#### Scenario: Role has a suite

- **WHEN** an operator states a reason to release a version that did not pass the suite of its role
- **THEN** the release is refused

### Requirement: Versions of a role agree on collecting changes

The system SHALL NOT start with a new version whose setting for collecting changes differs from that of the released version of its role.

#### Scenario: Reviewing role that would keep changes

- **WHEN** a new version of a role whose changes are discarded collects them
- **THEN** the system does not start, and names the role, the version and the setting
