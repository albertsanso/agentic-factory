# Spec Delta

## ADDED Requirements

### Requirement: Gates can need signed approvals

For a gate that its workflow definition marks so, the system SHALL accept an approval only as a signature: with the password of the approver, entered for this decision. This SHALL apply to every role of the gate, also to those that the policy adds. The record SHALL say that the approval was signed and what it means, and no other gate SHALL change.

#### Scenario: Signed approval

- **WHEN** a code owner approves a gate that needs signatures and enters their password
- **THEN** the approval is recorded with their name, the role, the time, the exact change and the meaning of the signature

#### Scenario: Without a signature

- **WHEN** an approver approves such a gate with an API token, or without entering the password
- **THEN** the decision is rejected with the reason, and the gate stays open

#### Scenario: Changes requested

- **WHEN** an approver requests changes at such a gate
- **THEN** no signature is needed, and the work returns

#### Scenario: Specification

- **WHEN** the gate about a specification needs a signature
- **THEN** only the requester can sign it

#### Scenario: Work that started before

- **WHEN** a work item follows a workflow version without signatures, and its project chose one with them later
- **THEN** its gates need no signature
