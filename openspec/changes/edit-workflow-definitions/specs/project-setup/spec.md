# Spec Delta

## MODIFIED Requirements

### Requirement: Projects choose a template

The system SHALL bind a project to one version of a workflow template, and SHALL offer only versions that result in a change and whose definition file exists or that were published in the portal and not retired.

#### Scenario: New template version

- **WHEN** a newer version of the template is published
- **THEN** the project keeps its version until an operator upgrades it, and the project shows that a newer one exists

#### Scenario: Template changed

- **WHEN** an operator chooses another version or template
- **THEN** new work follows it, and work that has started keeps its version

#### Scenario: File removed

- **WHEN** the definition file of the version that a project uses is removed
- **THEN** the project keeps using it, and shows that it can no longer be chosen

#### Scenario: Coverage cannot be measured

- **WHEN** the chosen version requires a coverage, and the system has no settings to measure it for a repository of the project
- **THEN** the project is rejected, and the repository is named

#### Scenario: Version retired

- **WHEN** a version from the portal that a project uses is retired
- **THEN** the project keeps using it, and shows that it can no longer be chosen

### Requirement: Templates change between iterations

The system SHALL switch a project to another template, another version of it, or another way to iterate only while none of its iterations is active or in review. A version that is published in the portal for a project with such an iteration SHALL wait, and SHALL apply once the iteration is closed and before the next one starts.

#### Scenario: Active iteration

- **WHEN** a person switches the template during an iteration
- **THEN** the switch is refused, and the end of the iteration is named as the earliest time

#### Scenario: Other settings

- **WHEN** an operator changes the members or budgets of a project during an iteration
- **THEN** the change is saved

#### Scenario: Published during an iteration

- **WHEN** an operator publishes a version for a project whose iteration is active
- **THEN** the iteration goes on with its version, the project shows the version that waits, and the next iteration starts with it

#### Scenario: Next iteration starts at once

- **WHEN** a person closes the iteration and starts the next one immediately
- **THEN** the next one follows the version that waited

#### Scenario: Project no longer fits

- **WHEN** the iteration is closed, and the project has nobody any more for an approver role that the waiting version requires
- **THEN** the project keeps its version, and shows the one that waits and the missing role
