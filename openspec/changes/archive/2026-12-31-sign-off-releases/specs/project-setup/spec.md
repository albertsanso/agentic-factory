# Spec Delta

## ADDED Requirements

### Requirement: Releases have approvers

The system SHALL complete the setup of a project, or a change to it, only when each approver role that its workflow names for releases is assigned to at least one member who has that role. It SHALL say when no repository of the project delivers pull requests, as it can then have no releases.

#### Scenario: Nobody named

- **WHEN** the workflow names `qa-lead` for releases and no member has that role in the project
- **THEN** the setup cannot be completed, and the role is named

#### Scenario: No pull requests

- **WHEN** a project without a repository on the platform chooses a workflow with releases
- **THEN** it is accepted, and the setup says that nothing can be released

### Requirement: Signing roles have somebody who can sign

The system SHALL complete the setup only when each role that must sign is assigned to at least one member who can sign in with a password. If specifications must be signed, it SHALL name the members who may submit intents and cannot sign.

#### Scenario: Approver without a password

- **WHEN** the only member with the role `code-owner` has no password, and the workflow needs their signature
- **THEN** the setup cannot be completed, and the role and the member are named

#### Scenario: Requester without a password

- **WHEN** a member who submits intents has no password, and specifications must be signed
- **THEN** the setup can be completed, and says that the work of this member would wait at its specification
