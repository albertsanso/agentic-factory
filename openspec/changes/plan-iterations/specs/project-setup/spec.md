# Spec Delta

## ADDED Requirements

### Requirement: Projects choose how they iterate

The system SHALL let a project choose between timeboxed iterations and continuous flow as a step of its setup, and SHALL offer only what its workflow template allows. A project with iterations SHALL set their length, the review time and agent budget of one iteration, and the review time and cost to expect of a work item. A project that chose nothing SHALL have continuous flow, and so SHALL the default project.

#### Scenario: Template requires iterations

- **WHEN** a template requires iterations
- **THEN** the project cannot choose continuous flow, and the reason is shown

#### Scenario: Approver of the scope

- **WHEN** a project chooses iterations with a template whose scope a `product-owner` approves, and no member has that role
- **THEN** the setup cannot be completed, and the role is named

#### Scenario: Upgrade

- **WHEN** a factory with projects is upgraded to a release with iterations
- **THEN** its projects have continuous flow, and their work goes on as before

### Requirement: Templates change between iterations

The system SHALL switch a project to another template, another version of it, or another way to iterate only while none of its iterations is active or in review.

#### Scenario: Active iteration

- **WHEN** a person switches the template during an iteration
- **THEN** the switch is refused, and the end of the iteration is named as the earliest time

#### Scenario: Other settings

- **WHEN** an operator changes the members or budgets of a project during an iteration
- **THEN** the change is saved

## MODIFIED Requirements

### Requirement: Setup is guided

The portal SHALL lead an operator through basics with the risk class, workflow template, repositories with members and approvers, iterations, and a final review, and SHALL create the project only when the review is confirmed. It SHALL name what is missing at the step where it belongs.

#### Scenario: Interrupted setup

- **WHEN** an operator leaves the setup and returns later, also from another browser
- **THEN** their entries are still there, and no project exists yet

#### Scenario: Something changed meanwhile

- **WHEN** a repository was given to another project between the setup and its confirmation
- **THEN** no project is created, and the review names the repository

#### Scenario: Requester opens the setup

- **WHEN** a requester opens the address of the setup
- **THEN** they get no form, and the portal says that operators set up projects
