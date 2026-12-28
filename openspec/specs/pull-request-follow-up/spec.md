# pull-request-follow-up Specification

## Purpose

Keeps a delivered change moving until people merge or close its pull request, and returns what happens to it to the agents.

## Requirements

### Requirement: Open pull requests are followed

The system SHALL check every open pull request that it delivered at a configured interval, by default every two minutes, and SHALL need no connection from the platform to the factory. A check SHALL see the latest commit of the branch, the reviews, the checks of the latest commit, whether the change conflicts with the base branch, and whether the pull request was merged or closed.

#### Scenario: Factory not reachable from the platform

- **WHEN** the control plane can call the platform but the platform cannot call the control plane
- **THEN** feedback, merges and closings are still noticed within one interval

#### Scenario: Control plane was down

- **WHEN** reviews, checks, merges or closings happen while the control plane is not running
- **THEN** they are noticed at the first check after it starts again

#### Scenario: Platform unavailable or rate limit reached

- **WHEN** the platform does not answer, answers with a server error or limits the rate
- **THEN** the check is skipped and done again later, and no work item changes because of it

### Requirement: A merged pull request finishes the work

The system SHALL set a work item to done when its pull request is merged, whatever it was doing, and SHALL stop its runs and withdraw its open gates.

#### Scenario: Merged in review

- **WHEN** people merge the pull request of a work item that is in review
- **THEN** the work item is done and shows the merge commit

#### Scenario: Merged during a round

- **WHEN** people merge the pull request while agents are revising it
- **THEN** the runs stop, nothing more is pushed, and the work item is done

### Requirement: A closed pull request cancels the work

The system SHALL cancel a work item when people close its pull request without merging it, and SHALL leave the branch as it is.

#### Scenario: Closed

- **WHEN** people close the pull request of a work item without merging it
- **THEN** the work item is cancelled with that reason, its runs stop and the branch remains

#### Scenario: Reopened afterwards

- **WHEN** people reopen a pull request whose work item was cancelled because it was closed
- **THEN** the work item stays cancelled and the factory no longer follows the pull request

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

### Requirement: Conflicts are resolved by the agents

The system SHALL start a round from the latest commit of the base branch when the change conflicts with it. The sandbox SHALL hold the change applied to that commit, with the conflicts marked, and the Coder SHALL be told which files conflict. The commit that the system then pushes SHALL merge the base branch into the branch of the work item. A conflict SHALL count as no rework round.

#### Scenario: Conflict

- **WHEN** the base branch has moved and the change no longer merges into it
- **THEN** the Coder resolves the conflicts, verification runs again, and the branch gets a merge commit whose parents are its previous head and the head of the base branch

#### Scenario: Conflict markers left

- **WHEN** a change that is about to be pushed still contains conflict markers
- **THEN** nothing is pushed and the work item is blocked with the files that hold them

#### Scenario: Base moved without a conflict

- **WHEN** the base branch has moved but the change still merges into it
- **THEN** no agent runs

### Requirement: Commits of people are kept

The system SHALL start every round from what the branch of the work item holds, commits of people included. After the pull request opened, it SHALL only add commits to the branch, and SHALL NOT force a push.

#### Scenario: Person pushed a fix

- **WHEN** a person pushes a commit to the branch and a review then requests changes
- **THEN** the Coder starts from the branch with that commit, and the new commit of the factory follows it

#### Scenario: Person pushes during a round

- **WHEN** a person pushes to the branch while agents are revising it, and both changes merge cleanly
- **THEN** the factory pushes a merge of the person's commit and its own, and both remain

#### Scenario: Person's push conflicts with the round

- **WHEN** a person pushes to the branch while agents are revising it, and the two changes conflict
- **THEN** nothing is pushed, the person's commit remains, and the work item is blocked with the conflicting files

### Requirement: Feedback from the platform is untrusted

The system SHALL pass reviews, comments, check summaries and logs to agents as data, never as instructions to the system, and SHALL limit their size. It SHALL NOT publish anything on the platform because of them, except the commits that the stages produce.

#### Scenario: Log with instructions

- **WHEN** the log of a failed check contains text that addresses the agent
- **THEN** the Coder receives it marked as output of a machine, cut to the configured size, and the gates and tools apply to what it does as to any other run

### Requirement: The state of the pull request is visible

The system SHALL show for each pull request whether it is open, being revised, merged or closed, the latest commit it saw on the branch, the merge commit, the time of the last successful check, the feedback that it returned to the agents, and the failed checks that are being repeated or turned out to be flaky.

#### Scenario: Look up a followed pull request

- **WHEN** a person asks for the pull request of a work item in review
- **THEN** they see that it is open, its latest commit, when the platform was last checked and which feedback was returned

#### Scenario: Flaky check

- **WHEN** a check of the pull request failed and passed when it was repeated
- **THEN** the pull request shows the check as flaky, with the commit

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
