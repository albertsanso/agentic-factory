# Spec Delta

## Purpose

Finds defects, vulnerabilities and weakened tests before a person is asked to approve.

## ADDED Requirements

### Requirement: Changes are reviewed independently

The system SHALL have every change reviewed by an agent that did not write it and cannot modify it.

#### Scenario: Finding

- **WHEN** the Reviewer finds a defect
- **THEN** the finding states location, severity and consequence, and goes to the Coder

### Requirement: Severe findings block

The system SHALL NOT let a change continue while it has an open security finding of high severity.

#### Scenario: Secret in the change

- **WHEN** a scan finds a credential in the change
- **THEN** the change does not continue and no pull request is opened

### Requirement: Weakened tests are flagged

The system SHALL flag removed or disabled tests, removed assertions and lower coverage.

#### Scenario: Deleted test

- **WHEN** a change deletes a failing test
- **THEN** a finding is raised even if the build is green

### Requirement: New dependencies are flagged

The system SHALL flag every new dependency with its source and licence.

#### Scenario: Unknown package

- **WHEN** a change adds a package that is not from an allowed registry
- **THEN** a finding of high severity is raised

### Requirement: Exit criteria hold a stage

The system SHALL finish a stage only when the exit criteria of its workflow definition are met, such as a minimum test coverage of the changed files.

#### Scenario: Coverage too low

- **WHEN** the coverage of the changed files is below the minimum
- **THEN** verification has failed, and the result names the measured and the required value
