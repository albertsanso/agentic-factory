# agent-canaries Specification

## Purpose

Limits the damage of an agent version that fails on real work, whether or not it was evaluated, by trying it on part of that work first.

## Requirements

### Requirement: Canaries get the work of chosen repositories

The system SHALL let an operator, and never an agent, start a canary of a version for named repositories. It SHALL accept only a version that could be released: one that was released before, that passed its evaluation or, if its role has no suite, for which the operator states a reason. New work items of these repositories SHALL get that version, and all others the released one. A role SHALL have at most one canary at a time.

#### Scenario: Other repository

- **WHEN** a work item starts in a repository that the canary does not name
- **THEN** it gets the released version

#### Scenario: Work in progress

- **WHEN** a canary starts while a work item of a named repository already uses the role
- **THEN** that work item keeps its version

#### Scenario: Not evaluated

- **WHEN** an operator starts a canary of a version that has not passed the evaluation of its role's suite
- **THEN** the request is refused with that reason

#### Scenario: Role without a suite

- **WHEN** an operator starts a canary for a role that has no suite and states a reason
- **THEN** the canary starts, and the record holds the reason and that the version was not evaluated

#### Scenario: Unknown repository

- **WHEN** an operator names a repository that the system does not have
- **THEN** the request is refused, and names the repository

#### Scenario: Second canary

- **WHEN** an operator starts a canary of a role that already has one
- **THEN** the request is refused, and names the running canary

### Requirement: Failing canaries end by themselves

The system SHALL end a canary when, from a configured number of work items on, its share of blocked work items or of failed runs exceeds a configured limit, or its average cost per work item exceeds the amount stated when it started. The limits that held when a canary started SHALL hold until it ends.

#### Scenario: Clear failure

- **WHEN** the share of blocked work items of the canary exceeds the limit
- **THEN** new work gets the released version again, and the record names the limit and the figures

#### Scenario: Too few results

- **WHEN** the first work item of a canary is blocked and the configured number is higher
- **THEN** the canary goes on

#### Scenario: Too expensive

- **WHEN** the canary has enough work items and their average cost is above the amount stated at its start
- **THEN** new work gets the released version again, and the record names the limit and the figures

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

### Requirement: People end canaries

The system SHALL let an operator withdraw a canary at any time with a stated reason, or end it by releasing its version under the rules for releases, and SHALL record who did it, when and why. It SHALL NOT release a canary by itself.

#### Scenario: Good results

- **WHEN** a canary has run without exceeding a limit
- **THEN** it keeps the work of its repositories only, until an operator decides

#### Scenario: Withdrawn

- **WHEN** an operator withdraws a canary
- **THEN** new work gets the released version, and work items that already use the canary finish with it

#### Scenario: Released

- **WHEN** an operator releases the version of a running canary
- **THEN** all new work of the role gets it, and the canary has ended as released

#### Scenario: Fell back just before the release

- **WHEN** a canary ends because of a limit while an operator asks to release its version
- **THEN** the release is refused with that reason, and new work keeps the version in use

#### Scenario: Another version released

- **WHEN** an operator releases another version of the role while a canary runs
- **THEN** work outside the canary gets that version, and the canary goes on

### Requirement: Canaries are visible

The system SHALL show operators and auditors each canary with its version, repositories, limits and figures, and how it ended. Others SHALL NOT learn from it which repositories exist.

#### Scenario: Running canary

- **WHEN** an auditor looks at a canary that has fewer work items than the configured number
- **THEN** they see how many count so far and the figures up to now

#### Scenario: Requester

- **WHEN** a requester lists the agents while a canary runs
- **THEN** they see which version is in canary, and not for which repositories

### Requirement: Versions show their defects

The system SHALL show operators and auditors, for each version of a role, how many of the changes that it wrote were reviewed after an automatic merge, and in how many of them a defect was found.

#### Scenario: Released version

- **WHEN** a defect is found in a change that the released version wrote
- **THEN** the version shows it, and stays released until a person decides otherwise

#### Scenario: Never reviewed

- **WHEN** no change of a version was reviewed
- **THEN** the version shows that, and not zero defects
