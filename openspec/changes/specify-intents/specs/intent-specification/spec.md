# Spec Delta

## Purpose

Makes sure that the factory builds what the requester meant.

## ADDED Requirements

### Requirement: Work starts from a specification

The system SHALL derive a specification with testable acceptance criteria before implementation, if the workflow has that stage.

#### Scenario: Unclear intent

- **WHEN** the intent allows different interpretations
- **THEN** the requester is asked and no code is written until the answer arrives

### Requirement: Duplicates are detected

The system SHALL point out open work items that ask for the same result.

#### Scenario: Same request twice

- **WHEN** an intent repeats an open work item
- **THEN** the requester can join it or continue with a new one

### Requirement: Verification uses the criteria

The system SHALL report for each acceptance criterion whether a test covers it.

#### Scenario: Criterion without a test

- **WHEN** a criterion has no passing test
- **THEN** the report names it as not covered

### Requirement: Specifications are versioned

The system SHALL keep every version of a specification, with the requirement it implements, and SHALL record which version was approved.

#### Scenario: Changed after approval

- **WHEN** an approved specification is changed
- **THEN** a new version exists that needs its own approval
