# Spec Delta

## ADDED Requirements

### Requirement: Agents can ask for context

The system SHALL let an agent version set the token limit of the context pack that its runs start with. Without the setting, its runs SHALL get no pack.

#### Scenario: Version without the setting

- **WHEN** a work item continues with a version that was published before the setting existed
- **THEN** its runs start without a pack, as before

#### Scenario: New version

- **WHEN** a new version with the setting is published
- **THEN** work items that have not used that role yet get a pack within that limit

#### Scenario: Invalid limit

- **WHEN** a definition gives a limit that is not a whole number between 1,000 and 50,000
- **THEN** the system does not start and names the folder
