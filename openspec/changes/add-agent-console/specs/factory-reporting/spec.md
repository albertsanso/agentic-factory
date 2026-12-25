# Spec Delta

## MODIFIED Requirements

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
