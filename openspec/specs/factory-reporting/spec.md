# factory-reporting Specification

## Purpose

Shows at a glance how well the factory delivers, where work waits and what needs a decision.

## Requirements

### Requirement: Key figures are reported

The system SHALL report for a period of 7, 14, 30 or 90 days and a chosen set of projects:

- lead time: the median time from the intent to the merge of its pull request, or to the end of the work if its repository has no pull requests
- acceptance: the share of the pull requests merged or closed by people in the period that were accepted without changes
- cost per merged pull request: the average cost of the work items whose pull request was merged

#### Scenario: Comparison

- **WHEN** the previous period of the same length has data
- **THEN** each figure shows its change, and whether that is better or worse

#### Scenario: Nothing to compare with

- **WHEN** the previous period has no data for a figure
- **THEN** the figure is shown without a change, and the answer says why

#### Scenario: No data

- **WHEN** nothing was merged in the period
- **THEN** the cost per merged pull request is reported as not available, not as zero

#### Scenario: Cost not fully known

- **WHEN** a model call of a merged work item had no known price
- **THEN** the cost is reported as a lower bound, and is not called better or worse

### Requirement: Figures say what they rest on

The system SHALL state for each figure how many work items it counts, and SHALL NOT count reviews of pull requests that people wrote.

#### Scenario: Few work items

- **WHEN** three pull requests were merged in the period
- **THEN** the cost per merged pull request is reported with the number three

#### Scenario: Work that came to nothing

- **WHEN** work was cancelled, or its pull request closed, in the period
- **THEN** its number and cost are reported next to the cost per merged pull request, and not mixed into it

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

### Requirement: Figures lead to their work items

The system SHALL list exactly the work items that a figure counts, with the value that each contributes, for the same period and projects as the figure.

#### Scenario: Not accepted

- **WHEN** a person opens the figure for acceptance
- **THEN** each counted pull request is listed with whether it was accepted without changes and, if not, why

#### Scenario: Time passes

- **WHEN** another pull request is merged after the figures were read
- **THEN** the list opened from those figures still holds the work items that they count

### Requirement: Work in progress is counted by stage

The system SHALL count each open work item exactly once, by its stage or, after the last one, by its delivery or review, and SHALL tell apart those that agents or the factory work on, that wait for a person, that are blocked and that are paused. Each count SHALL lead to exactly the work items that it counts.

#### Scenario: Different workflows

- **WHEN** projects use workflows with different stages
- **THEN** every open work item is counted exactly once, and stages with the same name are counted together

#### Scenario: Blocked work

- **WHEN** a work item is blocked by a question or a spent budget
- **THEN** it is counted as blocked, not as work in progress

#### Scenario: Waiting on GitHub

- **WHEN** the pull request of a work item waits for people
- **THEN** it is counted as in review, and not among the decisions that wait in the factory

### Requirement: Pending decisions are listed per person

The system SHALL give the signed-in user the open gates that they can decide, the scopes of iterations and changes of them that they can decide, and the blocked work items that they can answer or retry, each with the time since when it waits. It SHALL give an operator also the running canaries that have enough work items to be judged, the canaries that fell back within the last 7 days unless a later canary or a release of the role followed, and the agent versions that wait for their approval.

#### Scenario: Gate of another team

- **WHEN** a gate waits for approvers that do not include the user
- **THEN** its work item counts among those that wait for a decision, but the gate is not in the user's list

#### Scenario: Blocked again

- **WHEN** a work item was blocked, retried and blocked again
- **THEN** it waits since it was blocked the last time

#### Scenario: Auditor

- **WHEN** an auditor asks what needs them
- **THEN** the list is empty, and the counts are those of every project

#### Scenario: Canary with enough results

- **WHEN** a running canary reaches the number of work items from which it is judged without exceeding a limit
- **THEN** operators find it in their list, and requesters do not

#### Scenario: Canary fell back

- **WHEN** a canary fell back yesterday and nothing was decided about the role since
- **THEN** operators find it in their list, with the limit that it exceeded

#### Scenario: Own version waits for approval

- **WHEN** a version waits for a second person
- **THEN** every operator but its publisher finds it in their list

### Requirement: Iteration progress is shown

The system SHALL show for each active iteration how many of its committed requirements are delivered, by the same rule as the report of the iteration.

#### Scenario: Partially delivered requirement

- **WHEN** a requirement has criteria that no passing test covers
- **THEN** it does not count as delivered

### Requirement: Reports respect project access

The system SHALL include only projects that the user may see in figures, counts and lists, and SHALL NOT reveal that others exist.

#### Scenario: Member of one project

- **WHEN** a user belongs to one of three projects
- **THEN** all figures are calculated from that project and the default project alone

#### Scenario: Project of others

- **WHEN** a user asks for the figures of a project that they may not see
- **THEN** the answer is that for a project that does not exist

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

### Requirement: Campaigns are shown on the overview

The system SHALL show operators and auditors each campaign that has started and not ended, with the number of repositories that are done, open, failed and waiting. A stopped campaign SHALL be among the things that need an operator.

#### Scenario: Campaign stops

- **WHEN** a campaign stops
- **THEN** operators see it on the overview as waiting for them, with the cause

#### Scenario: Requester opens the overview

- **WHEN** a requester opens the overview
- **THEN** it names no campaign

### Requirement: Automatic merges are accepted by their review

The system SHALL count a pull request that the factory merged as accepted without changes only after a person reviewed it and found no defect, and as not accepted after a review that found one. Without a review it SHALL leave it out of the share, and SHALL report the number left out for this by itself. What counts against acceptance for other pull requests SHALL count here too.

#### Scenario: Not reviewed

- **WHEN** the factory merged a pull request that was not drawn, or whose review is still open
- **THEN** it counts for lead time and cost, and is left out of the share of acceptance

#### Scenario: No defect found

- **WHEN** the review of a pull request that the factory merged found no defect, and nobody had asked for changes before
- **THEN** it counts as accepted without changes

#### Scenario: Defect found

- **WHEN** the review of a pull request that the factory merged found a defect
- **THEN** it counts as not accepted, with that reason

#### Scenario: Returned at a gate

- **WHEN** a person asked for changes at a gate about the change, and the factory merged it later
- **THEN** it counts as not accepted, whatever its review found

### Requirement: Reviews of merges are among the pending decisions

The system SHALL give the signed-in user the merged changes that wait for a review that they can give, each with the time since when it waits. While automatic merging is stopped, it SHALL show operators that on the overview, with who stopped it and since when.

#### Scenario: Own work

- **WHEN** a code owner requested the work whose merge was drawn
- **THEN** it is not in their list, and is in that of another code owner of the project

#### Scenario: Stopped

- **WHEN** automatic merging is stopped
- **THEN** operators and auditors see it on the overview
