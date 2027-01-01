# Spec Delta

## ADDED Requirements

### Requirement: Actions on production wait at a gate

The system SHALL open a gate for the approver role on-call before an action on production, showing the report, the action and every input, and SHALL start nothing before it is approved.

#### Scenario: Approved in chat

- **WHEN** a person with the role on-call in the project approves in Slack
- **THEN** the action that the message showed is started

#### Scenario: Proposal changed

- **WHEN** a decision names an earlier proposal
- **THEN** it is refused

#### Scenario: Rejected

- **WHEN** the person on call asks for changes
- **THEN** nothing is started and the incident is analysed again with their comment
