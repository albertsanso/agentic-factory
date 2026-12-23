# Spec Delta

## MODIFIED Requirements

### Requirement: Changes are traceable to their intent

The system SHALL return, for a work item, its intent and requester, its runs with their agent versions and models, their model and tool calls, their reports and changes, the risk with its policy version, the approvals, what people did to it, and its pull request with the merge. It SHALL NOT return the content of conversations or tool calls.

#### Scenario: Audit request

- **WHEN** an auditor asks for the provenance of a work item whose pull request was merged
- **THEN** the chain from the intent to the merge commit is returned, with the name of each person who submitted, acted, approved or merged

#### Scenario: Work in progress

- **WHEN** an auditor asks for the provenance of a work item that has not ended
- **THEN** what exists so far is returned, and links that are not due yet are not called missing

#### Scenario: Unknown work item

- **WHEN** an auditor asks for a work item that does not exist
- **THEN** the answer says that it is unknown

### Requirement: Actions of people are recorded with their name

The system SHALL record who submitted an intent, requested a review, answered, retried, cancelled, paused or resumed a work item, changed a budget, decided a gate, replayed an event, activated a policy version or merged a pull request, and when. It SHALL take the name from the authenticated identity, and for a merge from the platform. It SHALL record only actions that took effect.

#### Scenario: Work cancelled

- **WHEN** a requester cancels the work item of somebody else
- **THEN** the journal holds the action with the name of the one who cancelled

#### Scenario: Budget raised

- **WHEN** an operator changes the budget of a work item
- **THEN** the journal holds the new amounts and the name of the operator

#### Scenario: Refused action

- **WHEN** a person tries to resume a work item that is not paused
- **THEN** the journal holds no such action

#### Scenario: Review requested

- **WHEN** a requester asks for the review of a pull request
- **THEN** the journal holds the request with their name, the repository and the number of the pull request

#### Scenario: Policy activated

- **WHEN** a security approver activates a policy version
- **THEN** the journal holds the version, the one before and their name, and not the reason
