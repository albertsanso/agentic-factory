# Spec Delta

## MODIFIED Requirements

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
