# Spec Delta

## MODIFIED Requirements

### Requirement: Failed checks return to the agents

The system SHALL return the work to the stage that its workflow names for feedback, by default the first one, when a check of the latest commit of the branch fails, once all checks of that commit have finished. The Coder SHALL receive the names of the failed checks, their summaries and the end of their logs, marked as output of a machine. Each such return SHALL count as a rework round. When a repository names the checks that count, only those SHALL count.

#### Scenario: Red build

- **WHEN** a check of the latest commit fails and the work item is in review
- **THEN** the Coder runs with the failed check, its summary and the end of its log, the stages and gates after it run again, and the pull request gets the new commit

#### Scenario: Rounds used up

- **WHEN** a check fails again after the last allowed rework round
- **THEN** the work item is blocked with the failed checks, and no agent runs

#### Scenario: Checks still running

- **WHEN** one check of the latest commit has failed and others still run
- **THEN** nothing happens until all have finished, and then all failed checks are returned together

#### Scenario: Check of an older commit

- **WHEN** a check fails for a commit that is no longer the latest of the branch
- **THEN** it is ignored

#### Scenario: Unlisted check

- **WHEN** the repository names the checks that count and another check fails
- **THEN** it is ignored

#### Scenario: Workflow with a specification

- **WHEN** a check fails for a work item whose workflow starts with a specification and names `implement` for feedback
- **THEN** the Coder runs with the failed check, the Analyst does not run, and the requester is not asked again

### Requirement: Requested changes return to the agents

The system SHALL return the work to the stage that its workflow names for feedback, by default the first one, when a review requests changes, if the reviewer may write to the repository. The Coder SHALL receive the review and its comments with file and line, marked as the words of a person and naming the reviewer. Each review SHALL be returned once.

#### Scenario: Changes requested on the platform

- **WHEN** a reviewer with write access requests changes on the pull request of a work item in review
- **THEN** the Coder receives the review and its comments, the stages and gates after it run again, and the pull request gets the new commit

#### Scenario: Reviewer without write access

- **WHEN** someone without write access to the repository requests changes
- **THEN** the review is ignored

#### Scenario: Review during a round

- **WHEN** a reviewer requests changes while agents are already revising the pull request
- **THEN** the review is returned after the new commit is pushed, in the next round

#### Scenario: Approvals and plain comments

- **WHEN** a review approves the pull request or only comments
- **THEN** no agent runs
