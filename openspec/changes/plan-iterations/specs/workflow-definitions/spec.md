# Spec Delta

## ADDED Requirements

### Requirement: Definitions can govern iterations

The system SHALL let a definition that results in a change say whether projects that choose it must work in iterations, which approver roles approve the scope of one, and which approve a change of that scope. A definition that says nothing SHALL leave the choice to the project and ask nobody. A definition that names approvers of the scope and none of its changes SHALL have the same approve both.

#### Scenario: Definition from before

- **WHEN** a definition that was published before iterations existed is read again
- **THEN** it is the same version with the same content, and projects choose freely

#### Scenario: Requester as approver

- **WHEN** a definition names `requester` as an approver of the scope
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Definition of a review

- **WHEN** a definition that results in a review has settings for iterations
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Required without a specification

- **WHEN** a definition requires iterations and has no stage that writes a specification
- **THEN** the system does not start, and names the file

#### Scenario: Shipped version

- **WHEN** a project with iterations chooses `standard@1.1.0`
- **THEN** a `product-owner` approves the scope and its changes, and its stages and gates are those of `standard@1.0.0`
