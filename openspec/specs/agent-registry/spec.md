# agent-registry Specification

## Purpose

Makes agent behaviour a versioned artifact that can be compared, pinned and reverted, and applies one version consistently to all the work of an agent on a work item.

## Requirements

### Requirement: Agents come from versioned configuration

The system SHALL read each agent definition, with its prompt, model, effort, tools, limit of tool calls and argument rules, from a configuration folder per role and version. A version is published when the system first starts with its folder.

#### Scenario: New prompt

- **WHEN** a folder with a new version of a role and a changed prompt is added and the system restarts
- **THEN** work items that have not used that role yet get the new prompt, without a change to the platform

#### Scenario: Unchanged agents

- **WHEN** the system runs with the definitions that ship with it
- **THEN** the Coder and the Tester work with the prompts, tools and limits they had before versions existed

### Requirement: Published versions do not change

The system SHALL reject a definition that reuses a published version of its role with different content.

#### Scenario: Edited prompt

- **WHEN** the prompt of a published version is edited without a new version
- **THEN** the system does not start, and names the role and the version

#### Scenario: Unchanged version

- **WHEN** the system restarts with the folder of a published version unchanged
- **THEN** the version is not published again

### Requirement: Invalid definitions are rejected

The system SHALL NOT start with an invalid definition, and SHALL name its folder. A definition is invalid if it has no prompt or no model, names a model that has no price, has a setting the system does not support, names a tool or an argument the system does not have, or has a malformed role, version or limit. It SHALL publish none of the definitions then.

#### Scenario: Unknown tool

- **WHEN** a definition lists a tool that does not exist
- **THEN** the system does not start, names the folder and the tool, and publishes no definition

#### Scenario: Rule on an unknown argument

- **WHEN** a rule of a definition names an argument that its tool does not have
- **THEN** the system does not start and names the folder, the tool and the argument

#### Scenario: No model

- **WHEN** a definition does not name a model
- **THEN** the system does not start and names the folder

#### Scenario: Model without a price

- **WHEN** a definition names a model that the price list does not have
- **THEN** the system does not start, names the folder and the model, and publishes no definition

### Requirement: New work uses the highest version

The system SHALL give a work item the highest version of a role among the definition folders when it first runs that role. It SHALL compare versions by number, not as text.

#### Scenario: Several versions

- **WHEN** the folders define the versions 1.9.0 and 1.10.0 of a role
- **THEN** a work item that runs that role for the first time gets 1.10.0

#### Scenario: Return to an earlier version

- **WHEN** the folder of the highest version is removed and the system restarts
- **THEN** work items that run that role for the first time get the highest version that is left

#### Scenario: Role without a version

- **WHEN** a workflow definition names a role that has no version among the folders
- **THEN** the system does not start, and names the workflow and the role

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

- **WHEN** a new version with the setting is published
- **THEN** work items that have not used that role yet get a pack within that limit

#### Scenario: Invalid limit

- **WHEN** a definition gives a limit that is not a whole number between 1,000 and 50,000
- **THEN** the system does not start and names the folder
