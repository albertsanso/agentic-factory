# Spec Delta

## RENAMED Requirements

- FROM: `### Requirement: The system does not merge`
- TO: `### Requirement: The system changes only its own branch`

## MODIFIED Requirements

### Requirement: The system changes only its own branch

The system SHALL push to no branch other than the branch of the work item, and SHALL force a push only before the pull request is open. It SHALL change a base branch only by merging a pull request of its own, and only as `automatic-merge` allows. It SHALL never merge or approve a pull request that a person opened.

#### Scenario: Push

- **WHEN** a work item is delivered
- **THEN** only the branch of the work item has changed in the repository

#### Scenario: Update after the pull request opened

- **WHEN** the branch of an open pull request gets a new commit from the factory
- **THEN** the previous head of the branch is an ancestor of the new one

#### Scenario: Automatic merging is off

- **WHEN** no project allows automatic merging
- **THEN** the system never asks the platform to merge

#### Scenario: Pull request of a person

- **WHEN** the factory has reviewed the pull request of a person without finding anything
- **THEN** it neither approves nor merges it
