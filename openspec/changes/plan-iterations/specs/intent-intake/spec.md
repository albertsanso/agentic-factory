# Spec Delta

## ADDED Requirements

### Requirement: Urgent work can run outside an iteration

The system SHALL accept an intent to a project whose workflow requires iterations only with a reason why it cannot wait for the next one. Such work SHALL pass the same stages, checks and gates as any other. In every other project an intent SHALL need no reason.

#### Scenario: Hotfix

- **WHEN** a requester submits an intent with a reason to a project that requires iterations
- **THEN** its work starts at once, whether an iteration is active or not, and the reason is shown with the work item

#### Scenario: Reason missing

- **WHEN** a requester submits an intent without a reason to such a project
- **THEN** it is rejected with a client error that names the reason as missing, and no work item is created

#### Scenario: Reviews and tests

- **WHEN** a person requests the review of a pull request, or tests, in such a project
- **THEN** no reason is needed
