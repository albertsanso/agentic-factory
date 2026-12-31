# Spec Delta

## ADDED Requirements

### Requirement: Campaigns are shown on the overview

The system SHALL show operators and auditors each campaign that has started and not ended, with the number of repositories that are done, open, failed and waiting. A stopped campaign SHALL be among the things that need an operator.

#### Scenario: Campaign stops

- **WHEN** a campaign stops
- **THEN** operators see it on the overview as waiting for them, with the cause

#### Scenario: Requester opens the overview

- **WHEN** a requester opens the overview
- **THEN** it names no campaign
