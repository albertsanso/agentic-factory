# iteration-planning Specification

## Purpose

Delivers requirements in increments whose scope and result are agreed.

## Requirements

### Requirement: Iterations have an agreed scope

The system SHALL start an iteration only with a scope that fits its capacity and was approved as the workflow requires. An approval SHALL be for the scope that the approver saw, and each required role SHALL be given by another person. The person who submitted the scope SHALL be able to approve it if they have the role. A project SHALL have at most one iteration that is planned, and one that is active or in review.

#### Scenario: Too much scope

- **WHEN** the proposed scope exceeds the capacity
- **THEN** the excess is named and the iteration does not start

#### Scenario: Iteration not active yet

- **WHEN** a project requires iterations and the scope of the next one is not approved
- **THEN** the work items of its requirements do not start

#### Scenario: Scope changed after an approval

- **WHEN** somebody changes a scope that one of two approvers has approved
- **THEN** the approval no longer counts, and the scope must be submitted again

#### Scenario: Nobody has to approve

- **WHEN** the workflow names no approver of the scope
- **THEN** the iteration starts when a person starts it

#### Scenario: Iteration before is not closed

- **WHEN** the scope is approved while the iteration before is active or in review
- **THEN** the iteration does not start, and the answer names the one that must be closed

### Requirement: Starting an iteration starts its work

The system SHALL create the work items of the committed requirements when the iteration starts, all or none, and SHALL start each once those that it waits for are done. The iteration SHALL keep the workflow version that the project had when it started.

#### Scenario: Dependency in the same iteration

- **WHEN** two committed requirements depend on each other in one direction
- **THEN** the work items of the dependent one start when those of the other are done

#### Scenario: Owner is gone

- **WHEN** the owner of a committed requirement may no longer submit intents to the project
- **THEN** the iteration does not start, and the requirement and the owner are named

### Requirement: Iterations end with a report

The system SHALL move an iteration into review when its time is over, or earlier when a person ends it, and SHALL start no further work items of it then. It SHALL report delivered and open requirements, covered criteria, open findings and cost, and SHALL keep the report unchanged once the iteration is closed.

#### Scenario: Unfinished work

- **WHEN** work is unfinished at the end
- **THEN** it is carried over or returned to the backlog by a recorded decision

#### Scenario: Carried-over requirement

- **WHEN** a partially delivered requirement is carried over
- **THEN** the next iteration marks it and counts only its open criteria

#### Scenario: Work that runs at the end

- **WHEN** the time of an iteration is over while a work item runs
- **THEN** it goes on, and it is cancelled only if its requirement is returned to the backlog, which the decision says before it is made

#### Scenario: Decision missing

- **WHEN** a person closes an iteration without a decision about one of its unfinished requirements
- **THEN** it is refused, and the requirement is named

#### Scenario: Work outside the scope

- **WHEN** intents without a requirement were submitted to the project during the iteration
- **THEN** the report lists them with their cost, and their reason if one was needed

### Requirement: Capacity covers people and agents

The system SHALL measure the capacity of an iteration in review time of people and in agent budget, and SHALL show how much of each the scope uses. Both SHALL be estimated from the number of work items with the amounts per work item that the project sets. The agent budget SHALL be a limit of the plan: the budgets of work items and runs stop agents, and this one does not.

#### Scenario: Review time exhausted

- **WHEN** a requirement fits the agent budget but not the remaining review time
- **THEN** adding it exceeds the capacity, and review time is named as the reason

#### Scenario: Estimate and result

- **WHEN** a person reads the report
- **THEN** it shows the estimated and the actual cost, and next to the estimated review time how many decisions people made and how long these waited, which it does not call review time

### Requirement: The scope is proposed with reasons

The system SHALL propose a scope from the goal, priorities, dependencies and capacity, split into work items, and SHALL give the reason for each requirement that it defers. An agent SHALL judge which requirements serve the goal and how they are split; the system itself SHALL apply priorities, dependencies and capacity. A person SHALL be able to plan without a proposal.

#### Scenario: Unmet dependency

- **WHEN** a requirement depends on something that is not ready
- **THEN** it is deferred, and the dependency is named

#### Scenario: Person disagrees

- **WHEN** the product owner adds or removes a requirement
- **THEN** their choice stays when the Planner is asked to plan again

#### Scenario: Requirement was split by a person

- **WHEN** a person has split a requirement and a proposal splits it otherwise
- **THEN** the split of the person stays

#### Scenario: Agent fails

- **WHEN** the agent fails or its proposal is not valid
- **THEN** the scope stays as it was, the reason is shown, and people can plan by hand or ask again

#### Scenario: Scope changed meanwhile

- **WHEN** a person changes the scope while the agent works
- **THEN** the proposal is applied around their change and never undoes it

### Requirement: Scope changes are controlled

The system SHALL change the scope of an active iteration only after an impact analysis and the approval that the workflow requires. The analysis SHALL name the affected work items with their state, the tests that cover the affected criteria, and the effort. A change SHALL say for each affected work item that is not done whether it goes on or is cancelled, and SHALL be applied completely or not at all.

#### Scenario: New version of a committed requirement

- **WHEN** a committed requirement gets a new version during the iteration
- **THEN** the affected work items, tests and effort are shown, and the old version applies until the change is approved

#### Scenario: Change refused

- **WHEN** the change is not approved
- **THEN** the new version waits in the backlog

#### Scenario: Change exceeds the capacity

- **WHEN** a change makes the scope exceed the capacity
- **THEN** it cannot be submitted, and the excess is named

#### Scenario: Work moved on

- **WHEN** an affected work item is finished or cancelled between the analysis and the approval
- **THEN** the change is not applied, and the analysis is shown again for another decision

### Requirement: Scopes can need signed approvals

For an iteration whose workflow asks for signatures, the system SHALL accept the approval of a scope, and of a change of it, only as a signature with the password of the approver. Refusing SHALL need none.

#### Scenario: Approval without a signature

- **WHEN** a product owner approves such a scope without entering their password
- **THEN** it is rejected with the reason, and the iteration does not start

#### Scenario: Look up the approval

- **WHEN** a person reads the iteration after it started
- **THEN** it shows who signed the scope, in which role and when
