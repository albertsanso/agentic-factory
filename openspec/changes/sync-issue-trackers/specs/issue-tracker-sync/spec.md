# Spec Delta

## Purpose

Lets teams use the factory from the tracker they already work in.

## ADDED Requirements

### Requirement: Issues start work

The system SHALL create one work item for an issue that is labelled for the factory by an authorised person.

#### Scenario: Same event twice

- **WHEN** the tracker delivers the same event twice
- **THEN** there is one work item

#### Scenario: Unauthorised label

- **WHEN** a person without permission sets the label
- **THEN** no work starts and the issue says why

### Requirement: Progress returns to the issue

The system SHALL post questions, status changes and the link to the pull request in the issue.

#### Scenario: Answer in the issue

- **WHEN** the requester answers a question in the issue
- **THEN** the blocked work item continues with the answer
