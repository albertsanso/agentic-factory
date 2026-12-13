# Spec Delta

## Purpose

Lets teams adopt the factory with the degree of control that their product needs.

## ADDED Requirements

### Requirement: Projects choose a template

The system SHALL bind a project to one version of a workflow template, with its own overrides.

#### Scenario: New template version

- **WHEN** a newer version of the template is published
- **THEN** the project keeps its version until someone upgrades it

### Requirement: Mandatory gates stay

The system SHALL reject an override that removes a gate that is mandatory for the project's risk class.

#### Scenario: Gate removed

- **WHEN** a custom template removes the human approval for tier 3
- **THEN** it is rejected and the missing gate is named

#### Scenario: Gate added

- **WHEN** an override adds a gate or requires a signature
- **THEN** it is accepted

### Requirement: Projects are separate

The system SHALL keep the work, knowledge and budgets of a project hidden from people outside it.

#### Scenario: Outsider

- **WHEN** a user who is not in a project asks for its work items
- **THEN** the request is refused

### Requirement: Templates can be compared

The system SHALL describe each template version by its use, stages, human gates, agent autonomy, iteration mode and the rules it enforces, and SHALL offer only those allowed for the risk class.

#### Scenario: High risk class

- **WHEN** a person chooses the risk class High
- **THEN** templates that lack a gate mandatory for that class cannot be chosen, and the reason is shown

### Requirement: Every gate has an approver

The system SHALL complete the setup of a project only when each human gate of its workflow names people or groups that can approve it.

#### Scenario: No release approver

- **WHEN** the workflow has a release gate and nobody is named for it
- **THEN** the setup cannot be completed, and the gate is named

### Requirement: Projects set their limits

The system SHALL apply the budget per work item of a project to its new work items.

#### Scenario: Budget changed

- **WHEN** the budget of a project changes
- **THEN** new work items get the new budget, and running ones keep theirs

### Requirement: Templates change between iterations

The system SHALL switch a project to another template only while none of its iterations is active.

#### Scenario: Active iteration

- **WHEN** a person switches the template during an iteration
- **THEN** the switch is refused, and the end of the iteration is named as the earliest time

### Requirement: Setup is guided

The portal SHALL lead through basics, workflow template, repositories and approvers, iterations and a final review, and SHALL create the project only when the review is confirmed.

#### Scenario: Interrupted setup

- **WHEN** a person leaves the setup and returns later
- **THEN** their entries are still there, and no project exists yet
