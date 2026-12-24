# Spec Delta

## MODIFIED Requirements

### Requirement: Acceptance without changes is defined

The system SHALL count a pull request as accepted without changes only if it was merged and no person requested a change at a gate about the change, requested changes on the pull request, or committed to its branch. A merge commit in which a person altered the delivered change SHALL count as such a commit. Failed checks, conflicts and merges that only bring in the base branch SHALL NOT count against it.

#### Scenario: Fixed right before the merge

- **WHEN** a person pushes a commit to the branch and merges the pull request before the factory looks at it again
- **THEN** it does not count as accepted without changes

#### Scenario: Branch brought up to date

- **WHEN** a person only merges the base branch into the branch and then merges the pull request
- **THEN** it counts as accepted without changes

#### Scenario: Changed while resolving a conflict

- **WHEN** a person rewrites the delivered code in the merge commit that resolves a conflict, and then merges the pull request
- **THEN** it does not count as accepted without changes, and the reason is that people committed to the branch

#### Scenario: Specification returned

- **WHEN** the requester asked for changes to the specification, and nobody to the code
- **THEN** the pull request counts as accepted without changes

#### Scenario: Pull request closed

- **WHEN** people close a pull request without merging it
- **THEN** it counts as not accepted

#### Scenario: Not known

- **WHEN** it is not known whether people committed to a merged branch, and nothing else speaks against its acceptance
- **THEN** the pull request is left out of the share, and the number left out is reported
