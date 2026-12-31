# Spec Delta

## ADDED Requirements

### Requirement: Time to production is reported

The system SHALL report the median time from the intent to the first deployment to production, for the work items that reached production in the period. The lead time SHALL still end with the merge, and each SHALL say what it measures.

#### Scenario: Merged and not deployed

- **WHEN** a work item was merged in the period and is not in production
- **THEN** it counts for the lead time and not for the time to production

#### Scenario: Deployed again

- **WHEN** a release is deployed to production a second time
- **THEN** its work items count with the first deployment only

#### Scenario: No deployments known

- **WHEN** no deployment was recorded for the chosen projects
- **THEN** the figure is reported as not available, not as zero

### Requirement: Releases are among the pending decisions

The system SHALL give the signed-in user also the releases that they can decide, each with the time since when it waits.

#### Scenario: Signed already

- **WHEN** a user has signed a release that waits for another role
- **THEN** it is not in their list
