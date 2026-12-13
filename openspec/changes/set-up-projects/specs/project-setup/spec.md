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

### Requirement: Projects are separate

The system SHALL keep the work, knowledge and budgets of a project hidden from people outside it.

#### Scenario: Outsider

- **WHEN** a user who is not in a project asks for its work items
- **THEN** the request is refused
