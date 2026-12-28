# Spec Delta

## ADDED Requirements

### Requirement: Flaky failures do not return to the agents

For a repository that allows failed builds to be repeated, the system SHALL return failed checks that can be repeated only after they were repeated and failed again. A failure that does not repeat SHALL return nothing and count as no rework round.

#### Scenario: Flaky failure

- **WHEN** a check of the latest commit fails, the repository allows repetitions, and the check passes when it is repeated
- **THEN** no agent runs, no rework round is counted, and the work item stays in review

#### Scenario: Failure repeats

- **WHEN** the repeated check fails again
- **THEN** the work returns as for a red build, and the Coder is told that the failure repeated

#### Scenario: Review while a check is repeated

- **WHEN** a reviewer requests changes while failed checks are being repeated
- **THEN** the review is returned at once, and does not wait for the repetition

#### Scenario: Repository that does not allow it

- **WHEN** a check fails in a repository that does not allow repetitions
- **THEN** it returns to the agents at once and counts as a rework round, as before

## MODIFIED Requirements

### Requirement: Failed checks return to the agents

The system SHALL return the work to the stage that its workflow names for feedback, by default the first one, when a check of the latest commit of the branch fails, once all checks of that commit have finished, repetitions included. The Coder SHALL receive the names of the failed checks, their summaries and the end of their logs, marked as output of a machine. Each such return SHALL count as a rework round. When a repository names the checks that count, only those SHALL count.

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

### Requirement: The state of the pull request is visible

The system SHALL show for each pull request whether it is open, being revised, merged or closed, the latest commit it saw on the branch, the merge commit, the time of the last successful check, the feedback that it returned to the agents, and the failed checks that are being repeated or turned out to be flaky.

#### Scenario: Look up a followed pull request

- **WHEN** a person asks for the pull request of a work item in review
- **THEN** they see that it is open, its latest commit, when the platform was last checked and which feedback was returned

#### Scenario: Flaky check

- **WHEN** a check of the pull request failed and passed when it was repeated
- **THEN** the pull request shows the check as flaky, with the commit
