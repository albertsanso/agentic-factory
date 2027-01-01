# Spec Delta

## ADDED Requirements

### Requirement: Automatic merges are recorded

The system SHALL record with each merge whether the factory did it. For its own merges it SHALL record the merged head, the tier, the policy version, the checks that passed, and whether the merge was drawn for review. The provenance of a change SHALL show the same, with the review and who gave it, and SHALL NOT name the missing person as a missing link.

#### Scenario: Merged by the factory

- **WHEN** the factory merges a pull request
- **THEN** the journal holds the merge with its grounds, and names no person

#### Scenario: Merged by a person

- **WHEN** a person merges a pull request in a project that allows automatic merging
- **THEN** the journal names that person, as before

#### Scenario: Merge from an earlier release

- **WHEN** a person asks for the provenance of a change that was merged before this release
- **THEN** it is shown as before

### Requirement: Decisions about automatic merging are recorded

The system SHALL record who stopped automatic merging and who lifted the stop, who changed the setting of a project, and who reviewed a merged change with which result, and when. It SHALL NOT record the reason or the description of a defect.

#### Scenario: Stopped and lifted

- **WHEN** one person stops automatic merging, and another one lifts the stop
- **THEN** the journal holds both with their names

#### Scenario: Defect found

- **WHEN** a person finds a defect in a merged change
- **THEN** the journal holds the work item, the result and their name, and nothing of the description
