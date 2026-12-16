# Spec Delta

## ADDED Requirements

### Requirement: Work in review can be paused and cancelled

The system SHALL let a person pause and cancel a work item whose pull request is in review. Feedback that arrives during a pause SHALL wait for the resume. Cancelling SHALL close the pull request and delete its branch, unless people pushed commits to it.

#### Scenario: Feedback during a pause

- **WHEN** a review requests changes or a check fails while the work item is paused in review
- **THEN** no agent runs until a person resumes the work item, and then the round runs with that feedback

#### Scenario: Resume without feedback

- **WHEN** a person resumes a work item that was paused in review and no feedback arrived
- **THEN** the work item is in review again and no agent runs

#### Scenario: Cancel in review

- **WHEN** a person cancels a work item in review whose branch holds only commits of the factory
- **THEN** the work item is cancelled, the pull request is closed and its branch is deleted

#### Scenario: Cancel with commits of people

- **WHEN** a person cancels a work item in review whose branch holds commits that people pushed
- **THEN** the work item is cancelled and the pull request is closed, but the branch remains

#### Scenario: Merge during a pause

- **WHEN** the pull request is merged while the work item is paused
- **THEN** the work item is done
