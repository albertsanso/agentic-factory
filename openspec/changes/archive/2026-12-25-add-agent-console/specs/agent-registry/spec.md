# Spec Delta

## MODIFIED Requirements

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
