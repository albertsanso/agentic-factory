# Spec Delta

## MODIFIED Requirements

### Requirement: Open gates can be listed

The system SHALL list to a person the open gates that they can decide now, with the work item, its repository and description, the stage, the tier, the missing roles and the time they have been waiting since, oldest first.

#### Scenario: Not an approver

- **WHEN** a person is not an approver of a gate, requested the work, or has already approved it
- **THEN** it is not in their list

#### Scenario: Own commit or unknown login

- **WHEN** the change of a gate holds commits that people pushed, and the person wrote one of them or has no known platform login
- **THEN** it is not in their list

#### Scenario: Read without deciding

- **WHEN** a person who may not decide a gate asks for the gates of a work item
- **THEN** they see them with evidence and decisions

## ADDED Requirements

### Requirement: A gate says whether the reader may decide it

The system SHALL tell a person who reads a gate for which of its roles they can decide now or, if for none, the reason. The answer SHALL follow the same rules as the decision itself.

#### Scenario: May decide

- **WHEN** a person with a missing approver role reads an open gate of somebody else's work
- **THEN** the gate names that role

#### Scenario: Requester reads the gate

- **WHEN** the requester reads the gate of their own work
- **THEN** it names no role and says that somebody else must decide

#### Scenario: Auditor reads the gate

- **WHEN** an auditor reads an open gate
- **THEN** it names no role and says that the approver role is missing
