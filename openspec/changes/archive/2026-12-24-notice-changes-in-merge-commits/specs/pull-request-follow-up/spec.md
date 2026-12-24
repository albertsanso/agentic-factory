# Spec Delta

## MODIFIED Requirements

### Requirement: Changes by people before the merge are noticed

The system SHALL record with a merge whether people changed the merged branch: whether it holds a commit of a person that is no merge, or a merge commit in which a person altered what was delivered. A merge commit that only brings in the base branch SHALL NOT count, neither one without a conflict nor one that resolves a conflict and keeps the delivered change as it was. Finding this out SHALL NOT delay or prevent that the merge is recorded, and it SHALL stay unknown if it cannot be found out.

#### Scenario: Commit after the last check

- **WHEN** a person pushes a commit and merges the pull request between two checks
- **THEN** the merge is recorded, and that people committed to the branch

#### Scenario: Platform does not answer

- **WHEN** the merge is known, but the commits of the pull request cannot be read
- **THEN** the merge is recorded, and it stays unknown whether people committed to the branch

#### Scenario: Base branch merged without a conflict

- **WHEN** a person merges the base branch into the branch and changes nothing else
- **THEN** it does not count as a change by people

#### Scenario: Conflict resolved, change kept

- **WHEN** the base branch edited the same lines, and a person resolves the conflict in a merge commit so that all lines of the delivered change stay as they were
- **THEN** it does not count as a change by people

#### Scenario: Change altered in a merge commit

- **WHEN** a person rewrites, drops or adds to the delivered lines in a merge commit, with or without a conflict
- **THEN** it is recorded that people committed to the branch

#### Scenario: Merge cannot be compared

- **WHEN** the merge is recorded, but a merge commit of a person cannot be compared, and no other commit of a person is on the branch
- **THEN** it stays unknown whether people committed to the branch
