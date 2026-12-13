# Spec Delta

## Purpose

Gives agents the code, decisions and standards they need without reading the whole repository each time.

## ADDED Requirements

### Requirement: Runs receive relevant context

The system SHALL provide each run with context that is ranked for its task and fits a configured token limit.

#### Scenario: Too much material

- **WHEN** more relevant material exists than fits
- **THEN** the highest ranked parts are included and the sources of all parts are named

### Requirement: The index is up to date

The system SHALL update the index of a repository within 15 minutes of a merge.

#### Scenario: Renamed class

- **WHEN** a class is renamed on the main branch
- **THEN** a search for the new name finds it and the old location is gone

### Requirement: Context respects access

The system SHALL only include material that belongs to the project of the work item.

#### Scenario: Other project

- **WHEN** another project contains a better match
- **THEN** it is not included
