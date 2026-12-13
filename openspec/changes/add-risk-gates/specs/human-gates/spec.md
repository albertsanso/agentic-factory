# Spec Delta

## Purpose

Puts people in control of the transitions whose risk requires it.

## ADDED Requirements

### Requirement: Gates pause the workflow

The system SHALL stop a work item at each gate that its workflow and tier require until a person decides.

#### Scenario: Approval

- **WHEN** an approver accepts
- **THEN** the next stage starts

#### Scenario: Changes requested

- **WHEN** an approver requests changes with a comment
- **THEN** the work returns with the comment to the stage that produced what was rejected

#### Scenario: Changes requested without a comment

- **WHEN** an approver requests changes without a comment
- **THEN** the decision is rejected and the gate stays open

### Requirement: Duties are separated

The system SHALL reject a decision by the requester of the work, by the author of any commit in the change, and by anyone who is not an approver of the gate.

#### Scenario: Requester approves

- **WHEN** the requester approves their own change
- **THEN** the decision is rejected and the gate stays open

### Requirement: Decisions apply to one version

The system SHALL open the gate again if the change is modified after approval.

#### Scenario: Change after approval

- **WHEN** the change differs from the approved one
- **THEN** the approval no longer counts

### Requirement: Gates can need several approvers

The system SHALL pass a gate that names several approver roles only when each of them has approved.

#### Scenario: One role missing

- **WHEN** one of two required roles has approved
- **THEN** the gate stays open and names the missing role

#### Scenario: One role requests changes

- **WHEN** one role has approved and another requests changes
- **THEN** the gate closes with that request

### Requirement: Approvals can require a signature

The system SHALL record for a signed approval the authenticated identity, the time and the exact version that was approved, and SHALL NOT allow the record to change.

#### Scenario: Signed merge approval

- **WHEN** an approver signs a merge gate
- **THEN** the record names the person, the time and the approved change

### Requirement: Gates show their evidence

The system SHALL attach the results that the decision rests on to a gate, each marked as passed or as needing attention, and SHALL keep them with the decision.

#### Scenario: Open point

- **WHEN** a check that does not block has an open point
- **THEN** the evidence names it as needing attention

### Requirement: Open gates can be listed

The system SHALL list the open gates that a person may decide, with kind, subject, project and the time they have been waiting.

#### Scenario: Not an approver

- **WHEN** a person is not an approver of a gate
- **THEN** it is not in their list
