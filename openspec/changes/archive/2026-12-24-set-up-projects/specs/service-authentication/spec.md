# Spec Delta

## MODIFIED Requirements

### Requirement: API users have the rights of their role

The system SHALL let requesters submit intents to the projects that they have access to, and read, answer, retry, pause, resume and cancel the work of those projects. It SHALL let only operators also change budgets, set up and change projects, and list or replay failed events, and SHALL give them access to every project. It SHALL let auditors read the work of every project, and SHALL refuse them everything that changes it.

#### Scenario: Requester raises a budget

- **WHEN** a requester tries to change the budget of a work item
- **THEN** the request is refused, and the budget stays as it was

#### Scenario: Operator raises a budget

- **WHEN** an operator changes the budget of a work item
- **THEN** the new budget applies

#### Scenario: Requester works with the work of others

- **WHEN** a requester answers a blocked work item that another user submitted to a project of both
- **THEN** the answer is accepted

#### Scenario: Auditor reads work

- **WHEN** an auditor reads a work item, its changes or its cost
- **THEN** they get it

#### Scenario: Auditor acts on work

- **WHEN** an auditor submits an intent, cancels a work item or changes a budget
- **THEN** the request is refused and has no effect

#### Scenario: Requester sets up a project

- **WHEN** a requester tries to set up or change a project
- **THEN** the request is refused and has no effect

### Requirement: API users can have approver roles

The system SHALL let the user configuration give requesters and operators approver roles, in addition to their role. In a project, a role SHALL count only for the members to whom the project assigns it; in the default project it counts for everybody who has it. It SHALL NOT let an auditor have any. Neither of the roles requester and operator SHALL include the right to decide a gate.

#### Scenario: Operator without an approver role

- **WHEN** an operator without an approver role approves a gate
- **THEN** the decision is refused

#### Scenario: Requester with an approver role

- **WHEN** a requester who has the approver role `code-owner` approves the work of somebody else in the default project
- **THEN** the approval counts

#### Scenario: Role withdrawn

- **WHEN** an approver role was removed from a user and the control plane was restarted
- **THEN** their further decisions for that role are refused, and earlier ones still count

#### Scenario: Process decides a gate

- **WHEN** an agent worker or a gateway tries to decide a gate
- **THEN** the call is refused

#### Scenario: Malformed approver role

- **WHEN** the user configuration has an empty or malformed approver role
- **THEN** the control plane stops with a message that names the entry

#### Scenario: Auditor with an approver role

- **WHEN** the user configuration gives an auditor an approver role
- **THEN** the control plane stops with a message that names the entry

#### Scenario: Role without an assignment

- **WHEN** a user has the approver role `code-owner`, and the project of a gate assigns that role to others only
- **THEN** their decision is refused
