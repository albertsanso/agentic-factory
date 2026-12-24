# Spec Delta

## MODIFIED Requirements

### Requirement: False positives can be accepted

The system SHALL let a person who holds the approver role `security` in the project of the work, who did not request the work, accept a finding of a scan for one work item with a reason. An accepted finding SHALL no longer hold the change, and SHALL stay visible with the person and the reason. The acceptance SHALL be recorded in the audit journal.

#### Scenario: Accepted

- **WHEN** a work item is blocked by a finding of a scan, a person with the role accepts it, and the work item is retried
- **THEN** the change continues, and the gate shows the finding with the person and the reason

#### Scenario: Requester accepts

- **WHEN** the person who requested the work accepts a finding, also with the role
- **THEN** it is rejected and the finding stays open

#### Scenario: Other value

- **WHEN** a finding was accepted and a later round changes the line that it is about
- **THEN** the acceptance does not count for the new line

#### Scenario: Without a reason

- **WHEN** a person accepts a finding without a reason
- **THEN** it is rejected

#### Scenario: Security approver of another project

- **WHEN** a person who has the approver role `security` accepts a finding in a project that does not assign it to them
- **THEN** it is refused, and the finding still holds the change
