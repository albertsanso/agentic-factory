# Spec Delta

## ADDED Requirements

### Requirement: Changes by people before the merge are noticed

The system SHALL record with a merge whether the merged branch holds commits of people, other than merges of the base branch. Finding this out SHALL NOT delay or prevent that the merge is recorded.

#### Scenario: Commit after the last check

- **WHEN** a person pushes a commit and merges the pull request between two checks
- **THEN** the merge is recorded, and that people committed to the branch

#### Scenario: Platform does not answer

- **WHEN** the merge is known, but the commits of the pull request cannot be read
- **THEN** the merge is recorded, and it stays unknown whether people committed to the branch
