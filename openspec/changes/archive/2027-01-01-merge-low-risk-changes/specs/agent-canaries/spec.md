# Spec Delta

## MODIFIED Requirements

### Requirement: Only failures of the agent count

The system SHALL count a work item of a canary as blocked if a run of the canary failed, if its rework rounds were used up with the canary taking part, or if the review of its merged change found a defect and the canary's role wrote that change. Failures that the agent did not cause SHALL NOT count, nor SHALL a run of any role that ends because its agent answered that it is blocked, which is how agents ask people.

#### Scenario: Rework rounds used up

- **WHEN** a work item is blocked because the change of the canary still has defects after the last rework round
- **THEN** it counts as blocked

#### Scenario: Model unavailable

- **WHEN** runs of the canary fail because the model cannot be reached
- **THEN** they do not count against it

#### Scenario: Question to the requester

- **WHEN** a work item waits because the agent of the canary asked a question about the intent
- **THEN** it does not count as blocked

#### Scenario: Agent gives up

- **WHEN** the agent of the canary, whatever its role, answers that it is blocked and cannot do the task
- **THEN** it does not count as blocked, as nothing tells this from a question

#### Scenario: Blocked work continues

- **WHEN** a person retries a work item that the canary failed on, and it then succeeds
- **THEN** it still counts as blocked

#### Scenario: Defect found after the merge

- **WHEN** a person finds a defect in a change that the factory merged and that the canary wrote
- **THEN** its work item counts as blocked, once, and the canary ends if that exceeds its limit

#### Scenario: Canary of another role

- **WHEN** such a defect is found, and the canary is of a role that only judged the change
- **THEN** it does not count against the canary

## ADDED Requirements

### Requirement: Versions show their defects

The system SHALL show operators and auditors, for each version of a role, how many of the changes that it wrote were reviewed after an automatic merge, and in how many of them a defect was found.

#### Scenario: Released version

- **WHEN** a defect is found in a change that the released version wrote
- **THEN** the version shows it, and stays released until a person decides otherwise

#### Scenario: Never reviewed

- **WHEN** no change of a version was reviewed
- **THEN** the version shows that, and not zero defects
