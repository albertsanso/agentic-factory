# Spec Delta

## ADDED Requirements

### Requirement: Specifications keep the criteria of a requirement

The system SHALL accept a specification of a work item that belongs to a requirement only if it has a criterion with the ID of each acceptance criterion that the work item serves. It SHALL be able to have further ones.

#### Scenario: Criterion left out

- **WHEN** the Analyst leaves out one of these IDs
- **THEN** the run ends without a specification, the work item is blocked, and the reason names the ID

#### Scenario: Further criterion

- **WHEN** the Analyst adds a criterion with an ID of its own
- **THEN** the specification is accepted, and the coverage of that criterion does not count for the requirement

#### Scenario: Intent without a requirement

- **WHEN** the work item belongs to no requirement
- **THEN** its specification is judged as before
