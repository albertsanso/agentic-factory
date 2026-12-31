# Spec Delta

## ADDED Requirements

### Requirement: Campaigns are managed in the portal

The system SHALL let operators describe a campaign, follow its search, choose repositories and pilot, start, stop, resume and end it, and leave out waiting repositories. Auditors SHALL see the same without the actions, and requesters no entry for it.

#### Scenario: Before the start

- **WHEN** an operator is about to start a campaign
- **THEN** the page names the number of repositories, the pilot, the limits, those that need a specification of their own, and that starting approves the brief

#### Scenario: Follow a campaign

- **WHEN** an operator opens a running campaign
- **THEN** repositories that need a person come first, each with its state, its pull request and a link to its work item

#### Scenario: Stopped campaign

- **WHEN** a campaign has stopped
- **THEN** its page says why, and what resuming will do, before the operator resumes it

#### Scenario: Requester

- **WHEN** a requester signs in
- **THEN** the navigation shows no campaigns
