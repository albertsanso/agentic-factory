# Spec Delta

## ADDED Requirements

### Requirement: Decisions about requirements and iterations are recorded

The system SHALL record who wrote a version of a requirement, changed its priority, started its work, submitted, approved or refused a scope or a change of it, and started, ended or closed an iteration, with the project, the numbers and versions concerned and what was decided about unfinished work. It SHALL record that an iteration ended because its time was over without naming a person. The entries SHALL hold no text of a requirement, goal or comment.

#### Scenario: Scope approved

- **WHEN** a product owner approves the scope of an iteration
- **THEN** the journal holds the project, the iteration, the role, their name and the digest of the scope

#### Scenario: Requirement returned

- **WHEN** a person closes an iteration and returns a requirement to the backlog
- **THEN** the journal holds the decision with their name, and the cancelled work items have entries of their own

#### Scenario: Provenance of a change

- **WHEN** an auditor asks for the provenance of a change that implements a requirement
- **THEN** the answer names the requirement with its version, and the iteration if there was one
