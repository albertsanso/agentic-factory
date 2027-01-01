# change-delivery Specification

## Purpose

Brings the agents' work into the team's normal review process as a pull request.

## Requirements

### Requirement: Finished work becomes a pull request

The system SHALL deliver a work item whose last stage, and its gate if any, has passed, if its workflow results in a change and its repository is configured for pull requests. The first delivery SHALL push the change to a branch of its own and open one pull request against the base branch; later deliveries SHALL update both. While the pull request is open the work item SHALL be in review, and it SHALL be done only when the pull request is merged.

#### Scenario: Delivered

- **WHEN** the last stage of a work item succeeds, or its gate is approved, and the repository is configured for pull requests
- **THEN** a branch for the work item holds one commit on the base commit with exactly the collected change, a pull request from it is open, and the work item is in review

#### Scenario: Delivered again after feedback

- **WHEN** a work item in review returns to its stages because of feedback and its last stage and gate pass again
- **THEN** the same branch gets a new commit with the new change on top of its previous head, the same pull request shows it, and the work item is in review again

#### Scenario: Repository without pull requests

- **WHEN** the last stage of a work item succeeds and its repository is not configured for pull requests
- **THEN** the work item is done with the patch only, as before

#### Scenario: Retry after a crash

- **WHEN** pushing or opening the pull request is repeated after a crash, or the same event is processed twice
- **THEN** there is still exactly one branch and one pull request for the work item, and each round added at most one commit

#### Scenario: Nothing changed

- **WHEN** the collected change of a finished work item is empty and no pull request was opened for it
- **THEN** no branch or pull request is created, and the work item is done and shows that nothing changed

#### Scenario: Look up the pull request

- **WHEN** a person asks for the pull request of a work item
- **THEN** they get its status, number, address, branch and commit, or a not-found answer before delivery started

#### Scenario: Result is a review

- **WHEN** the last stage of a work item succeeds and its workflow results in a review
- **THEN** no branch is pushed and no pull request is opened, and the review is posted instead

### Requirement: What is delivered is what was approved

The system SHALL deliver the change with the same digest as the one collected from the sandbox and decided at the gate, on the commit that the agents started from.

#### Scenario: Patch differs

- **WHEN** the change found at delivery has another digest than the one requested
- **THEN** nothing is pushed and the work item is blocked with that reason

#### Scenario: Base commit unknown to the platform

- **WHEN** the base commit of the change does not exist in the repository on the platform
- **THEN** nothing is pushed and the work item is blocked with that reason

### Requirement: Pull requests describe the work

The system SHALL give each pull request a title from the intent and a description with the intent, the risk tier and its reasons, the decisions at gates with their approvers, the latest report of each stage marked as written by an agent, the open and the accepted findings of the checks, the coverage that the factory measured if a stage required a gain, and the work item.

#### Scenario: Report with mentions

- **WHEN** an agent's report names a user with `@`, an issue with `#`, or contains a keyword that closes an issue
- **THEN** the description shows the text, and the platform notifies nobody and closes nothing because of it

#### Scenario: Open findings

- **WHEN** a change with a new dependency is delivered
- **THEN** the description lists the finding with its severity, location, source and licence

#### Scenario: Gain in coverage

- **WHEN** a change whose workflow requires a gain in coverage is delivered
- **THEN** the description shows the coverage before and after, apart from what agents wrote

### Requirement: Failed deliveries block the work

The system SHALL block a work item, with the reason, when delivery fails in a way that a repetition cannot fix. It SHALL retry failures that may pass, such as an unavailable platform, without blocking.

#### Scenario: App not installed

- **WHEN** the platform refuses access to the repository
- **THEN** the work item is blocked with a reason that names the repository and the missing access

#### Scenario: Platform unavailable

- **WHEN** the platform does not answer or answers with a server error
- **THEN** delivery is tried again later and the work item stays in delivery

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

### Requirement: Credentials are short-lived

The system SHALL use credentials that are limited to one repository, to pushing and pull requests, and to reading checks, commit statuses and the logs of checks, and that expire within an hour. To run failed jobs again and to read deployments it SHALL use separate credentials that can each do nothing else, only for a repository whose settings ask for it. It SHALL keep them out of sandboxes, prompts, logs, error messages, URLs and files.

#### Scenario: Push

- **WHEN** a branch is pushed
- **THEN** the credential is used outside the sandbox only, and appears neither in the arguments of a process nor in a file of the workspace

#### Scenario: Other repository

- **WHEN** a credential issued for one repository is used for another
- **THEN** the platform refuses it

#### Scenario: Error from the platform

- **WHEN** Git or the platform fails with a message that contains the credential
- **THEN** neither the log nor the reason of the work item contains it

#### Scenario: Missing App settings

- **WHEN** a repository is configured for pull requests and the credentials of the App are missing or unreadable
- **THEN** the control plane does not start, and names what is missing

#### Scenario: Missing read permission

- **WHEN** the App may not read the checks or logs of a repository
- **THEN** the pull request is still followed for reviews, conflicts, merges and closings, and the control plane logs once which permission is missing

#### Scenario: Jobs are run again

- **WHEN** the system runs the failed jobs of a build again
- **THEN** it uses a credential for that repository that can neither push nor comment, and no other call uses it

#### Scenario: Repetition not allowed

- **WHEN** no repository allows repetitions
- **THEN** the system never asks for a credential that can run jobs

#### Scenario: Deployments not permitted

- **WHEN** the installation has not accepted the permission to read deployments
- **THEN** pull requests and their checks are followed as before, the log names the permission once, and deployments can still be reported

### Requirement: Pull requests lead to their issue

The system SHALL name, in the description of the pull request of work from an issue, that issue in the form with which GitHub closes it on the merge. It SHALL show the text that came from the issue so that it mentions nobody and closes no other issue.

#### Scenario: Merge

- **WHEN** people merge such a pull request into the default branch
- **THEN** GitHub closes its issue

#### Scenario: Issue that names others

- **WHEN** the description of the issue holds a closing keyword with the number of another issue, or a mention
- **THEN** the pull request closes only its own issue, and its description notifies nobody of the mention

#### Scenario: Work without an issue

- **WHEN** the pull request of work from the API is opened
- **THEN** its description is as before
