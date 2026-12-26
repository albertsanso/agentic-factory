# agent-registry Specification

## Purpose

Makes agent behaviour a versioned artifact that can be compared, pinned and reverted, and applies one version consistently to all the work of an agent on a work item.

## Requirements

### Requirement: Agents come from versioned configuration

The system SHALL read each agent definition, with its prompt, model, effort, tools, limit of tool calls and argument rules, from a configuration folder per role and version, or take it from an operator who bases it on a published version. A version from a folder is published when the system first starts with its folder, and one from an operator at once. Both SHALL be used alike from then on.

#### Scenario: New prompt

- **WHEN** a folder with a new version of a role and a changed prompt is added, the system restarts and a person releases the version
- **THEN** work items that have not used that role yet get the new prompt, without a change to the platform

#### Scenario: Unchanged agents

- **WHEN** the system runs with the definitions that ship with it
- **THEN** the Coder and the Tester work with the prompts, tools and limits they had before versions existed

#### Scenario: Version without a folder

- **WHEN** a version that an operator published in the portal is released and the system restarts
- **THEN** new work still gets it, although no folder has it

### Requirement: Published versions do not change

The system SHALL reject a definition that reuses a published version of its role with different content.

#### Scenario: Edited prompt

- **WHEN** the prompt of a published version is edited without a new version
- **THEN** the system does not start, and names the role and the version

#### Scenario: Unchanged version

- **WHEN** the system restarts with the folder of a published version unchanged
- **THEN** the version is not published again

### Requirement: Invalid definitions are rejected

The system SHALL NOT start with an invalid definition, and SHALL name its folder and publish no definition. A definition is invalid if it has no prompt or no model, names a model without a price, has a setting the system does not support, names a tool that is neither built in nor configured for an external server, names an argument that a built-in tool does not have, or has a malformed role, version or limit.

#### Scenario: Unknown tool

- **WHEN** a definition lists a tool that does not exist
- **THEN** the system does not start, names the folder and the tool, and publishes no definition

#### Scenario: External tool that waits for approval

- **WHEN** a definition lists a configured external tool that nobody has approved
- **THEN** the system starts and publishes the version, and its runs do without the tool until it is approved

#### Scenario: Rule on an unknown argument

- **WHEN** a rule of a definition names an argument that its built-in tool does not have
- **THEN** the system does not start and names the folder, the tool and the argument

#### Scenario: No model

- **WHEN** a definition does not name a model
- **THEN** the system does not start and names the folder

#### Scenario: Model without a price

- **WHEN** a definition names a model that the price list does not have
- **THEN** the system does not start, names the folder and the model, and publishes no definition

### Requirement: New work uses the released version

The system SHALL give a work item the released version of a role when it first runs that role, unless a canary of the role names the repository of the work item: it SHALL then give it the version of the canary. Each role has one released version. A role that has none when the system starts SHALL get the highest version among the definition folders as its released version; versions are compared by number, not as text.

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

#### Scenario: Repository of a canary

- **WHEN** a canary of a role names a repository and a work item of that repository first runs the role
- **THEN** it gets the version of the canary

### Requirement: A work item keeps its agent versions

The system SHALL run every attempt and every later run of a role in a work item with the version that its first run of that role got, including rework rounds and rounds of pull-request feedback, and after a restart.

#### Scenario: New version between attempts

- **WHEN** a new version is published after the first attempt of a run fails
- **THEN** the second attempt uses the version of the first

#### Scenario: New version between rework rounds

- **WHEN** a new version of the Coder is published while the Tester checks the Coder's work and then finds defects
- **THEN** the Coder fixes them with the version it implemented the task with

#### Scenario: Version removed from configuration

- **WHEN** the folder of a version that a work item uses is removed and the system restarts
- **THEN** the work item finishes with that version

### Requirement: Definitions are consistent across processes

The system SHALL apply the prompt, model, effort, tools, limit and rules of the run's version in every process that takes part in a run, and no process SHALL use agent settings of its own instead.

#### Scenario: Processes restart at different times

- **WHEN** a new version has been published and the worker, the tool gateway and the LLM gateway were started at different times
- **THEN** each run uses the prompt, tools and model of its own version throughout

#### Scenario: Different models per role

- **WHEN** the version of the Coder names one model and the version of the Tester another
- **THEN** the model calls of each run go to the model of its own version

### Requirement: Agent versions are visible

The system SHALL show, with each work item and each of its runs, the role and version of the agent that did the work.

#### Scenario: Work item after a new version

- **WHEN** a person looks at a work item that started before a new version was published
- **THEN** they see the version that the work item used, not the newest one

### Requirement: Changes of an agent can be discarded

The system SHALL let an agent version state that its changes are discarded. It SHALL then keep the report of each run and store no change set, whatever the agent did in its sandbox. Without the setting, changes SHALL be collected.

#### Scenario: Discarded

- **WHEN** a run of such a version writes files and succeeds or finds defects
- **THEN** its report is stored, and the next stage starts from the change that this run started from

#### Scenario: Unknown value

- **WHEN** a definition gives the setting a value that the system does not support
- **THEN** the system does not start and names the folder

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
