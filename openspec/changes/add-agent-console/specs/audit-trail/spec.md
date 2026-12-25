# Spec Delta

## MODIFIED Requirements

### Requirement: Actions of people are recorded with their name

The system SHALL record who submitted an intent, requested a review, answered, retried, cancelled, paused or resumed a work item, changed a budget, decided a gate, replayed an event, activated a policy version, set up or changed a project, published, approved or declined an agent version, or merged a pull request, and when. It SHALL take the name from the authenticated identity, and for a merge from the platform. It SHALL record only actions that took effect.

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

#### Scenario: Project changed

- **WHEN** an operator changes the risk class or the approvers of a project
- **THEN** the journal holds the project, each changed setting with its old and new value, and the name of the operator

#### Scenario: Agent version published

- **WHEN** an operator publishes an agent version in the portal
- **THEN** the journal holds the role, the version, the one it is based on, the names of the changed settings and their name, and neither the prompt nor the reason
