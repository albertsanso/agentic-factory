# Spec Delta

## ADDED Requirements

### Requirement: Changes of an agent can be discarded

The system SHALL let an agent version state that its changes are discarded. It SHALL then keep the report of each run and store no change set, whatever the agent did in its sandbox. Without the setting, changes SHALL be collected.

#### Scenario: Discarded

- **WHEN** a run of such a version writes files and succeeds or finds defects
- **THEN** its report is stored, and the next stage starts from the change that this run started from

#### Scenario: Unknown value

- **WHEN** a definition gives the setting a value that the system does not support
- **THEN** the system does not start and names the folder
