# Spec Delta

## ADDED Requirements

### Requirement: Work in delivery can be cancelled and retried

The system SHALL show that a work item is in delivery while its pull request is being opened. It SHALL let people cancel it, and retry it when delivery failed, but not pause or answer it.

#### Scenario: Cancel during delivery

- **WHEN** a person cancels a work item in delivery
- **THEN** the work item is cancelled and no pull request remains open for it; one that opened in between is closed and its branch deleted

#### Scenario: Retry after a failed delivery

- **WHEN** a person retries a work item that was blocked because delivery failed
- **THEN** delivery is tried again with the same change and branch, and no agent runs

#### Scenario: Answer after a failed delivery

- **WHEN** a person answers a work item that was blocked because delivery failed
- **THEN** the answer is rejected, because no agent would read it

#### Scenario: Pause during delivery

- **WHEN** a person pauses a work item in delivery
- **THEN** the request is rejected, because no stage is left to hold back
