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
- **THEN** the work returns to implementation with the comment

### Requirement: Duties are separated

The system SHALL reject a decision by the requester of the work, and by anyone who is not an approver of the gate.

#### Scenario: Requester approves

- **WHEN** the requester approves their own change
- **THEN** the decision is rejected and the gate stays open

### Requirement: Decisions apply to one version

The system SHALL open the gate again if the change is modified after approval.

#### Scenario: Change after approval

- **WHEN** the change differs from the approved one
- **THEN** the approval no longer counts
