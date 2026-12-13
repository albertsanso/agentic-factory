# Spec Delta

## Purpose

Makes the delivery process versioned configuration that can change without a platform release.

## ADDED Requirements

### Requirement: Workflows come from configuration

The system SHALL read workflow definitions with stages, agent roles and limits from versioned configuration files.

#### Scenario: New stage

- **WHEN** a definition with an extra stage is published as a new version
- **THEN** new work items run that stage without a change to the platform

### Requirement: Invalid definitions are rejected

The system SHALL reject a definition that names an unknown agent role, repeats a stage or reuses a published version with different content.

#### Scenario: Unknown role

- **WHEN** a definition names an agent role that is not configured
- **THEN** it is rejected with the file and the stage, and no work starts with it

### Requirement: Running work keeps its version

The system SHALL finish each work item with the workflow version it started with.

#### Scenario: Version changes meanwhile

- **WHEN** a new version is published while a work item runs
- **THEN** that work item continues with the old version
