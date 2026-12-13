# Spec Delta

## Purpose

Makes the factory usable for people who do not work with its API.

## ADDED Requirements

### Requirement: Progress is visible

The portal SHALL show the stages, reports, changes and cost of a work item that the user may see.

#### Scenario: Running work item

- **WHEN** a stage finishes while the page is open
- **THEN** the page shows the result without being reloaded

### Requirement: Decisions are informed

The portal SHALL show the change, findings and risk tier next to the decision at a gate.

#### Scenario: Review

- **WHEN** an approver opens a gate
- **THEN** the difference to the target branch and all open findings are visible before the decision

### Requirement: Agent content is displayed safely

The portal SHALL display content written by agents without executing it.

#### Scenario: Script in a report

- **WHEN** a report contains a script
- **THEN** it is shown as text

### Requirement: Work items can be found

The portal SHALL list the work items that the user may see, with stage, tier and cost, and SHALL filter them by project, stage and status.

#### Scenario: Blocked work

- **WHEN** a user filters by blocked work items
- **THEN** each result shows why it is blocked

### Requirement: Work items show their position

The portal SHALL show for a work item the finished, current and upcoming stages of its own workflow version, its gates with the decisions taken, and its runs.

#### Scenario: Different workflow

- **WHEN** a work item runs a workflow without a specification stage
- **THEN** that stage is not shown

#### Scenario: Blocked work item

- **WHEN** a work item is blocked
- **THEN** the reason and the possible actions are shown first

### Requirement: Work items show what they deliver

The portal SHALL show the chain from requirement to specification, acceptance criteria with their test results, changes, pull request and deployment, as far as it exists.

#### Scenario: Not deployed yet

- **WHEN** a work item has a pull request but no deployment
- **THEN** the chain shows the deployment as outstanding

### Requirement: Work can be started and continued

The portal SHALL let a user submit an intent, and answer, retry, pause or cancel a work item, if the user has the right to do so.

#### Scenario: Answer a question

- **WHEN** the requester answers the question of a blocked work item
- **THEN** the work item continues, and the question and answer stay visible

### Requirement: Open decisions are in one place

The portal SHALL list the open gates that the user may decide, with kind, subject, project and waiting time, and SHALL show their number on every page.

#### Scenario: Filter by kind

- **WHEN** the user filters by merge approvals
- **THEN** only open merge gates are listed, and the total number stays visible

#### Scenario: Decided by someone else

- **WHEN** another approver decides a gate while the list is open
- **THEN** the gate leaves the list without a reload

### Requirement: Decisions are deliberate

The portal SHALL name the effect of a decision, state whether it is a signature, and require a comment when changes are requested.

#### Scenario: Request without a comment

- **WHEN** a user requests changes without a comment
- **THEN** nothing is sent, and the missing comment is pointed out

#### Scenario: User may not decide

- **WHEN** a user opens a gate that the separation of duties forbids them to decide
- **THEN** the reason is shown in place of the decision buttons

### Requirement: Missing data is named

The portal SHALL say when a figure or section has no data, and SHALL NOT show it as zero or as passed.

#### Scenario: Cost unknown

- **WHEN** the cost of a work item is not recorded
- **THEN** the page says that it is not available

### Requirement: Status is understandable for everyone

The portal SHALL state every status in words in addition to colour, use one colour only for what waits for a person, and work with a keyboard, with a screen reader and on narrow screens.

#### Scenario: Keyboard only

- **WHEN** a user decides a gate without a mouse
- **THEN** every step is reachable, and the focus is visible
