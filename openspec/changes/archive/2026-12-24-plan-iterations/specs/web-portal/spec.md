# Spec Delta

## ADDED Requirements

### Requirement: Requirements are managed in the portal

The portal SHALL show the backlog of a project in its order and each requirement with its versions, criteria with their coverage, work items and pull requests, and SHALL let those who may do so write, change, prioritise, split and start requirements.

#### Scenario: Change with effect on running work

- **WHEN** a person writes a new version of a requirement that has running work
- **THEN** the portal says which work items keep the old version before it is saved

#### Scenario: Auditor

- **WHEN** an auditor opens the backlog
- **THEN** they see it without any action

### Requirement: Iterations are planned in the portal

The portal SHALL show an iteration with its goal, its capacity and how much of it is used, the backlog next to the committed scope, and the reason of each deferral. It SHALL say in words what the colour of a bar means.

#### Scenario: Agent plans

- **WHEN** a person asks for a proposal
- **THEN** the page says that an agent plans, stays usable, and shows the result without a reload

#### Scenario: Scope over the capacity

- **WHEN** a person adds a requirement that does not fit
- **THEN** it is added, the excess is named, and the scope cannot be submitted until it fits

### Requirement: Decisions about scopes are with the others

The portal SHALL list the scopes, and changes of a scope, that the user may approve with the other open decisions, and SHALL include them in the number that it shows on every page. It SHALL allow a decision only about the scope that it shows.

#### Scenario: Scope changed while it was read

- **WHEN** the scope changes while an approver reads it
- **THEN** their approval is refused, and the portal shows the new scope

### Requirement: Iterations are closed in the portal

The portal SHALL show the report of an iteration in review, SHALL ask for a decision about each unfinished requirement, and SHALL name the work items that a decision cancels before it is sent.

#### Scenario: Requirement with an open pull request

- **WHEN** a person returns a requirement whose work item has an open pull request
- **THEN** the portal says that this pull request will be closed
