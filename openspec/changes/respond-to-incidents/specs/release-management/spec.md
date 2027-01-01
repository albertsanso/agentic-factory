# Spec Delta

## ADDED Requirements

### Requirement: Deployments without a release are recorded

The system SHALL record deployments of every repository that names its production environment, whether or not a release holds them, and the work items that each brought to production.

#### Scenario: Project without releases

- **WHEN** a commit with the work of two work items since the last deployment reaches production
- **THEN** both show as deployed, without a version

#### Scenario: First deployment known

- **WHEN** no earlier deployment to production is known
- **THEN** it is recorded, and no work item is said to be in it

#### Scenario: Reported by a pipeline

- **WHEN** a pipeline reports the same deployment twice
- **THEN** it is recorded once
