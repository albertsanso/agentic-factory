# Spec Delta

## ADDED Requirements

### Requirement: API users can have approver roles

The system SHALL let the user configuration give any API user approver roles, in addition to the role requester or operator. Neither of these two SHALL include the right to decide a gate.

#### Scenario: Operator without an approver role

- **WHEN** an operator without an approver role approves a gate
- **THEN** the decision is refused

#### Scenario: Requester with an approver role

- **WHEN** a requester who has the approver role `code-owner` approves the work of somebody else
- **THEN** the approval counts

#### Scenario: Role withdrawn

- **WHEN** an approver role was removed from a user and the control plane was restarted
- **THEN** their further decisions for that role are refused, and earlier ones still count

#### Scenario: Process decides a gate

- **WHEN** an agent worker or a gateway tries to decide a gate
- **THEN** the call is refused

#### Scenario: Malformed approver role

- **WHEN** the user configuration has an empty or malformed approver role
- **THEN** the control plane stops with a message that names the entry
