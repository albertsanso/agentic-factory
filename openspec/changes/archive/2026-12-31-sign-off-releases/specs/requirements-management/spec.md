# Spec Delta

## MODIFIED Requirements

### Requirement: Requirements are traceable

The system SHALL trace each requirement to its criteria, work items, pull requests, tests and deployments, and derive its status from them: open, planned, in progress, partially delivered, delivered or deployed. Nobody SHALL be able to set it. A criterion SHALL count as covered when every work item that serves it is done and the Tester named a passing test for it in each. A requirement SHALL count as deployed when it is delivered and all its work items reached production.

#### Scenario: Some criteria covered

- **WHEN** passing tests cover two of four criteria and the work items are merged
- **THEN** the requirement counts as partially delivered, and the two open criteria are named

#### Scenario: Everything covered

- **WHEN** all work items are done and passing tests cover every criterion
- **THEN** the requirement counts as delivered

#### Scenario: Delivered requirement gets a new version

- **WHEN** a new version changes one criterion of a delivered requirement and leaves the others
- **THEN** only the changed criterion is open again

#### Scenario: Release in production

- **WHEN** the releases with all work items of a delivered requirement reached production
- **THEN** the requirement counts as deployed, and names the versions

#### Scenario: Part in production

- **WHEN** one of two work items of a delivered requirement reached production
- **THEN** the requirement still counts as delivered, and shows which work item is not deployed

#### Scenario: Criterion verified by a person

- **WHEN** a release was signed with a statement in place of a test for a criterion
- **THEN** the criterion still counts as not covered by a test, and the requirement as partially delivered

#### Scenario: Project without releases

- **WHEN** a person reads a delivered requirement of a project whose workflow has no releases
- **THEN** it says that deployments are not recorded
