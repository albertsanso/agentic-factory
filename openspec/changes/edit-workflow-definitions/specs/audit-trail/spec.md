# Spec Delta

## ADDED Requirements

### Requirement: Changes of workflows are recorded

The system SHALL record who published or retired a workflow version in the portal, and when, with the name from the authenticated identity. The entry of a publication SHALL hold the difference to the version that it is based on.

#### Scenario: Workflow version published

- **WHEN** an operator publishes a workflow version in the portal
- **THEN** the journal holds the version, the one it is based on, each changed setting with its old and new value, whether it has less control, the projects that move to it and the name of the operator, and not the reason

#### Scenario: Workflow version retired

- **WHEN** an operator retires a workflow version
- **THEN** the journal holds the version and their name, and not the reason

#### Scenario: Refused publication

- **WHEN** a publication is refused
- **THEN** the journal holds no publication
