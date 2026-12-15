# Spec Delta

## MODIFIED Requirements

### Requirement: Finished work becomes a pull request

The system SHALL deliver a work item whose last stage, and that stage's gate if it has one, has passed, if its repository is configured for pull requests. To deliver it the first time, the system SHALL push the collected change to a branch of its own and open one pull request against the base branch of the repository. Later deliveries of the same work item SHALL update that branch and pull request. Once the pull request is open, the work item SHALL be in review and SHALL show it; it SHALL be done only when the pull request is merged.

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

### Requirement: The system does not merge

The system SHALL change no branch other than the branch of the work item, and SHALL NOT merge pull requests. It SHALL force a push only before the pull request is open.

#### Scenario: Push

- **WHEN** a work item is delivered
- **THEN** only the branch of the work item has changed in the repository

#### Scenario: Update after the pull request opened

- **WHEN** the branch of an open pull request gets a new commit from the factory
- **THEN** the previous head of the branch is an ancestor of the new one

### Requirement: Credentials are short-lived

The system SHALL use credentials that are limited to one repository, to pushing and pull requests, and to reading checks, commit statuses and the logs of checks, and that expire within an hour. It SHALL keep them out of sandboxes, prompts, logs, error messages, URLs and files.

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
