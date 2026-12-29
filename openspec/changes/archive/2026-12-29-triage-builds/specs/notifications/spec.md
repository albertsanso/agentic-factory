# Spec Delta

## ADDED Requirements

### Requirement: People are told about a broken base branch

The system SHALL tell the author of the failed commit when the diagnosis of a broken base branch is posted, if the user configuration links their account on the platform and they have access to the project, and otherwise the operators. When such a diagnosis is blocked, it SHALL tell the operators, as it has no requester. The message SHALL hold nothing of the diagnosis or the log.

#### Scenario: Author is known

- **WHEN** the diagnosis of a commit is posted whose author is a user with a chat account
- **THEN** that person gets one message with the repository, the commit and a link to the comment, and the operators get none

#### Scenario: Author is unknown

- **WHEN** no user is linked to the author of the commit, or that user cannot be reached
- **THEN** the operators get the message

#### Scenario: Diagnosis blocked

- **WHEN** the work item of an automatic diagnosis is blocked
- **THEN** the operators are told, with a link to the work item

#### Scenario: Flaky build

- **WHEN** the failure of a watched branch was flaky
- **THEN** nobody gets a message
