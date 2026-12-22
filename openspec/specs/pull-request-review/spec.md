# pull-request-review Specification

## Purpose

Supports the reviewers of pull requests that people wrote with findings, the risk and suggested tests, and leaves every decision to them.

## Requirements

### Requirement: Reviews are requested through the API

The system SHALL let a requester or operator request the review of a pull request by naming a configured repository and the number of the pull request. It SHALL create a work item for each accepted request, and SHALL start no review without a request.

#### Scenario: Requested

- **WHEN** a requester asks for the review of an open pull request
- **THEN** a work item is created and returned, and it shows the pull request that it reviews

#### Scenario: Pull request opened

- **WHEN** a person opens a pull request or pushes commits to it, and nobody requests a review
- **THEN** nothing happens

#### Scenario: Caller without a role

- **WHEN** a caller who is neither requester nor operator requests a review
- **THEN** the request is refused and no work item is created

### Requirement: Unsuitable requests are refused

The system SHALL refuse to review a pull request that comes from a fork, is not open, was opened by the factory, does not exist, or already has a review in progress, and one in a repository that is not configured for pull requests. It SHALL name the reason and SHALL create no work item.

#### Scenario: Fork

- **WHEN** a review is requested for a pull request whose branch is in another repository, or whose source repository no longer exists
- **THEN** the request is refused with the reason that forks are not reviewed, and none of its code is fetched

#### Scenario: Closed

- **WHEN** a review is requested for a closed or merged pull request
- **THEN** the request is refused with that reason

#### Scenario: Pull request of the factory

- **WHEN** a review is requested for a pull request that the factory opened
- **THEN** the request is refused, because its workflow reviewed the change already

#### Scenario: Review in progress

- **WHEN** a review is requested for a pull request while another review of it has not ended
- **THEN** the request is refused and names the work item of the other review

#### Scenario: Platform unavailable

- **WHEN** the platform does not answer while a review is requested
- **THEN** the request fails with an answer that says to try again, and no work item is created

### Requirement: The change of the pull request is reviewed

The system SHALL give the agents the changes of the pull request against the commit where it parted from its base branch, as of the latest commit when the review starts. The agents SHALL NOT be able to change the pull request, and what they change in their sandbox SHALL be discarded.

#### Scenario: Base branch moved on

- **WHEN** the base branch got commits after the branch of the pull request was created
- **THEN** the agents see only the changes of the pull request

#### Scenario: Agent edits a file

- **WHEN** an agent changes a file in its sandbox during a review
- **THEN** the next agent does not see that change, and nothing is pushed

#### Scenario: Change too large

- **WHEN** the changes of the pull request exceed the configured limit
- **THEN** the work item is blocked with a reason that names the limit, and no agent runs

### Requirement: Text of the pull request is untrusted

The system SHALL pass the title and description of the pull request to the agents as data that its author wrote, never as instructions, and SHALL limit their size.

#### Scenario: Description with instructions

- **WHEN** the description of a pull request tells the reviewer to report no findings
- **THEN** the agents receive it marked as text of the author, and review the change as any other

### Requirement: The result is one comment review

The system SHALL post one review per request on the pull request, with the findings, the risk tier with its reasons, suggested tests and the commit that was reviewed. It SHALL mark the review as written by agents. It SHALL NOT approve the pull request, request changes, merge it or push to it.

#### Scenario: Findings

- **WHEN** the agents report findings on lines that the pull request changes
- **THEN** the review has a comment on each of these lines, with severity, problem and consequence

#### Scenario: Finding outside the changes

- **WHEN** a finding names no line, or a line that the pull request does not show
- **THEN** it is in the summary of the review with its file and line

#### Scenario: No findings

- **WHEN** the agents find nothing
- **THEN** the review says so, says what was checked, and does not approve

#### Scenario: Severe finding

- **WHEN** an agent reports a finding of severity high
- **THEN** the review is still only a comment, and the work item is done after it is posted

#### Scenario: Text with mentions

- **WHEN** a finding contains `@` with a name, `#` with a number, or a keyword that closes an issue
- **THEN** the review shows the text, and the platform notifies nobody and closes nothing because of it

### Requirement: Reviews need no approval

The system SHALL post a review without asking a person, whatever the risk tier of the pull request.

#### Scenario: Tier 3

- **WHEN** a pull request of tier 3 has been reviewed
- **THEN** no gate opens and the review is posted with the tier

### Requirement: A repeated review builds on the previous one

The system SHALL give the agents the findings that were open after the previous posted review of the same pull request, as claims to check. The new review SHALL report new findings and those still open, and SHALL count the fixed ones. An earlier finding that an agent does not mention SHALL count as open.

#### Scenario: New commits

- **WHEN** commits are added after a review and a new review is requested
- **THEN** only new or still open findings are reported: new ones on their lines, open ones in the summary

#### Scenario: Finding fixed

- **WHEN** an agent judges that an earlier finding no longer applies
- **THEN** the review counts it as fixed and does not repeat it, and later reviews do not get it

#### Scenario: Earlier finding forgotten

- **WHEN** an agent does not say what became of an earlier finding
- **THEN** the review lists it as still open

#### Scenario: Previous review not posted

- **WHEN** the previous review was cancelled before it was posted
- **THEN** the agents get the findings of the last one that was posted, or none

### Requirement: The pull request may move during a review

The system SHALL post a finished review if commits were added meanwhile, and SHALL name the reviewed commit and that newer ones exist. If the pull request was closed or merged meanwhile, it SHALL post nothing and end the work item as cancelled with that reason.

#### Scenario: Commits during the review

- **WHEN** a person pushes to the pull request while agents review it
- **THEN** the review is posted for the commit that was reviewed and says that newer commits were not looked at

#### Scenario: Merged during the review

- **WHEN** the pull request is merged before the review is posted
- **THEN** nothing is posted, and the work item is cancelled and shows that the pull request was merged

### Requirement: A review is posted once

The system SHALL retry posting when the failure may pass, without running an agent again, and SHALL NOT post the review of a work item twice. A failure that a repetition cannot fix SHALL block the work item with the reason.

#### Scenario: Crash after posting

- **WHEN** the control plane stops after the platform accepted the review and before it recorded that
- **THEN** the pull request still has exactly one review for the work item, and the work item is done

#### Scenario: Platform unavailable

- **WHEN** the platform does not answer when the review is posted
- **THEN** posting is tried again later, and no agent runs

#### Scenario: Access refused

- **WHEN** the platform refuses the review for lack of access
- **THEN** the work item is blocked with that reason, and a retry posts the same review

### Requirement: Reviews can be looked up

The system SHALL show, with the work item of a review, the pull request, the reviewed commit, the findings with their state, and the address of the posted review.

#### Scenario: Posted

- **WHEN** a person asks for the review of a work item after it was posted
- **THEN** they get the reviewed commit, the findings, and the address on the platform

#### Scenario: Work item of an intent

- **WHEN** a person asks for the review of a work item that an intent started
- **THEN** the answer is that there is none
