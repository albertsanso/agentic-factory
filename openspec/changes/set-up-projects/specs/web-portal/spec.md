# Spec Delta

## MODIFIED Requirements

### Requirement: Work items can be found

The portal SHALL list the work items, newest first, with their project, status, stage, tier and cost, and SHALL filter them by project, repository, stage and status. A filtered list SHALL have an address that can be shared.

#### Scenario: Blocked work

- **WHEN** a user filters by blocked work items
- **THEN** each result shows why it is blocked

#### Scenario: Many work items

- **WHEN** there are more work items than fit on a page, and new ones arrive while a user moves on through them
- **THEN** no work item is left out or shown twice

#### Scenario: Project that the user does not see

- **WHEN** a requester opens the shared address of a list that is filtered by a project of others
- **THEN** the list is empty, and nothing says that the project exists
