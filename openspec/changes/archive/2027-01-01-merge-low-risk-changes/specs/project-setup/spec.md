# Spec Delta

## ADDED Requirements

### Requirement: Projects choose what merges without a person

The system SHALL let a project allow automatic merging up to tier 0 or up to tier 1, with the share of merges that people review afterwards. A project that says nothing SHALL NOT have it. The system SHALL refuse it for a project without a member who can review, and for a workflow version that no change of that tier could be merged with. It SHALL warn about each repository of the project in which nothing can merge alone.

#### Scenario: New project

- **WHEN** a project is set up without this setting
- **THEN** people merge all its pull requests

#### Scenario: Workflow does not fit

- **WHEN** a project allows tier 1, and its workflow version has no stage that only judges
- **THEN** it is refused, and what is missing is named

#### Scenario: Nobody can review

- **WHEN** a project allows automatic merging and assigns `code-owner` to nobody
- **THEN** it is refused, and the role is named

#### Scenario: Repository without named checks

- **WHEN** a repository of the project names no checks that count
- **THEN** the setting is accepted with a warning that names the repository

#### Scenario: Client of an earlier release

- **WHEN** a change of a project does not mention the setting
- **THEN** the project keeps what it has

## MODIFIED Requirements

### Requirement: Weakening a project needs a security approver

The system SHALL let only an operator who also has the approver role `security` change the risk class of a project, take a repository out of it, allow automatic merging, raise its tier, or lower the share of merges that people review. Any operator SHALL be able to turn automatic merging off, lower its tier or raise the share.

#### Scenario: Lower class

- **WHEN** an operator without the approver role `security` changes the class of a project from `high` to `low`
- **THEN** it is refused, and the class stays

#### Scenario: Repository taken out

- **WHEN** an operator without the approver role `security` removes a repository from a project
- **THEN** it is refused, and the repository stays

#### Scenario: Automatic merging allowed

- **WHEN** an operator without the approver role `security` sets up or changes a project so that it allows automatic merging
- **THEN** it is refused, and people go on merging

#### Scenario: Automatic merging turned off

- **WHEN** an operator without the approver role `security` turns automatic merging off
- **THEN** it applies from the next merge on
