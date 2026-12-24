# Spec Delta

## ADDED Requirements

### Requirement: Projects choose how they iterate

The system SHALL let a project choose between timeboxed iterations and continuous flow as a step of its setup, and SHALL offer only what its workflow template allows.

#### Scenario: Template requires iterations

- **WHEN** a template requires iterations
- **THEN** the project cannot choose continuous flow, and the reason is shown

### Requirement: Templates change between iterations

The system SHALL switch a project to another template only while none of its iterations is active.

#### Scenario: Active iteration

- **WHEN** a person switches the template during an iteration
- **THEN** the switch is refused, and the end of the iteration is named as the earliest time
