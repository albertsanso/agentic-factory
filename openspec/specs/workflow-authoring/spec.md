# workflow-authoring Specification

## Purpose

Lets teams change their delivery process safely, with the effect known before it applies to real work.

## Requirements

### Requirement: Changes start as a draft

The system SHALL keep edits to a workflow in a draft that starts from a published version and that no work item uses, and SHALL show that unpublished changes exist. All operators SHALL work on the same draft of a workflow.

#### Scenario: Work starts while a draft exists

- **WHEN** a work item starts while a draft has unpublished changes
- **THEN** it uses the published version

#### Scenario: Left and continued

- **WHEN** an operator leaves an incomplete draft, and another operator opens it later
- **THEN** all entries are still there, with who changed them last and when

#### Scenario: Two people change a draft

- **WHEN** an operator saves a draft that somebody else changed after they had read it
- **THEN** it is refused, and nothing is overwritten

#### Scenario: Workflow of a team

- **WHEN** an operator starts a draft from `standard@1.1.0` under a name that no workflow has
- **THEN** publishing it creates a workflow with this name, and `standard` stays as it is

### Requirement: Stages can be edited

The system SHALL let an operator add, move and remove stages, and change the agent, rework, exit criteria and gate of each, the stage for feedback, the rules for iterations and the description. It SHALL show the resulting definition as text that is valid as a definition file. What an agent must produce, and whether its changes are kept, SHALL follow from the agent and not from the draft.

#### Scenario: Gate made stricter

- **WHEN** an operator requires `security` from tier 1 on at a gate
- **THEN** the draft and its text show the role with that tier

#### Scenario: Text used as a file

- **WHEN** the text of a version is put into a definition file under another number
- **THEN** the system starts with it, and its stages, gates and criteria are the same

#### Scenario: Review workflow

- **WHEN** an operator starts a draft from a version that results in a review
- **THEN** it is refused with that reason

### Requirement: Mandatory gates are locked

The editor SHALL mark the approvals, checks and the approved specification that the active policy and the risk classes of the chosen projects demand, with the source of each, and SHALL allow only stricter settings for them. Approvals of the policy SHALL be asked for after the last stage whatever the draft says.

#### Scenario: Removing the merge gate

- **WHEN** an operator tries to remove the last gate of a draft for a project with risk class `high`
- **THEN** the approvals of the policy and the class stay, and the reason names the class and the tiers

#### Scenario: Removing a check

- **WHEN** an operator removes the check `secrets` from a draft for a project whose class demands it
- **THEN** the draft cannot be published, and the reason names the project, the class and the check

#### Scenario: No project chosen

- **WHEN** a draft for no project lacks what a class demands
- **THEN** it can be published, and the classes that cannot choose it are named with the reason

### Requirement: Drafts are checked before publishing

The system SHALL publish a draft only if it is valid by the rules for definition files, and if on every way that work can take through it, computed with the rules by which work really moves on, a change is delivered only with the approvals and checks that are demanded, each given after the last agent that could change the code. The check SHALL run no agent. The system SHALL check again when the draft is published, whatever was shown before.

#### Scenario: Not valid

- **WHEN** a draft names a rework stage that comes later
- **THEN** it cannot be published, and the stage and the setting are named

#### Scenario: Code changed after its checks

- **WHEN** a draft for a class that demands checks has a stage with the Coder after the stage with these checks
- **THEN** it cannot be published, and the way, the stage and the check are named

#### Scenario: Draft edited after the check

- **WHEN** a person publishes a draft that somebody else changed after they had seen its check
- **THEN** it is refused, and the person is told who changed it

#### Scenario: Policy activated meanwhile

- **WHEN** a stricter policy version was activated after the check was shown, and a chosen project does not meet it with the draft
- **THEN** publishing is refused with what is missing

### Requirement: The effect is shown on recent work

The system SHALL compare a draft with the version it is based on, on recent work items that followed the same workflow, from what was recorded about them: who would have been asked, which checks would have run, which would have been blocked for too many rework rounds, and an estimate of the cost per work item. It SHALL say that this is computed, how many work items it rests on, and what it cannot show. It SHALL NOT keep a draft from being published because of it.

#### Scenario: Less scrutiny

- **WHEN** nobody would have been asked about a past change with the draft, and a code owner was
- **THEN** the work item is named with both, and marked as less scrutiny

#### Scenario: Higher cost

- **WHEN** the draft has an additional stage whose agent worked on the same work items
- **THEN** the estimated difference per work item is shown, and publishing stays possible

#### Scenario: Agent without work

- **WHEN** the draft has a stage with an agent that did no work in the sample
- **THEN** the estimate is shown as a lower bound, and the agent is named

#### Scenario: No work yet

- **WHEN** no work item has followed the workflow yet
- **THEN** the system says so, and the draft is checked and can be published all the same

### Requirement: Publishing creates a version

The system SHALL publish a draft directly as a new, unchangeable version that it numbers itself, without a restart, and SHALL move the projects that the person chose to it. No other project, and not the default project, SHALL change. If a chosen project cannot follow the version, nothing SHALL be published.

#### Scenario: Chosen projects

- **WHEN** an operator publishes a version for one of two projects that follow the same workflow
- **THEN** new work of that project starts with it, and the other project keeps its version and shows that a newer one exists

#### Scenario: Running work

- **WHEN** a version is published while work items run
- **THEN** they finish with the version they started with

#### Scenario: Project that does not fit

- **WHEN** a chosen project has nobody for an approver role of the new version
- **THEN** nothing is published, and the project and the role are named

#### Scenario: Nothing changed

- **WHEN** a draft equals a published version of its workflow that was not retired
- **THEN** publishing is refused, and that version is named

#### Scenario: Published twice at once

- **WHEN** two versions of one workflow are published at the same time
- **THEN** each gets a number of its own, and no version is overwritten

### Requirement: Only authorised people publish

The system SHALL accept the publication of a workflow only from an operator, and never from an agent. If the version has less control than the one it is based on, the operator SHALL also have the approver role `security`. Less control is a gate, approver role, check or judging stage that is gone or comes too early to cover the final change, a role that is asked only from a higher tier, a weaker threshold, or a weaker rule for iterations.

#### Scenario: Agent tries to publish

- **WHEN** a request to publish carries the identity of a run or an agent worker
- **THEN** it is refused and recorded

#### Scenario: Operator removes the review

- **WHEN** an operator without the approver role `security` publishes a draft without the stage of the Reviewer that its base has
- **THEN** it is refused, the stage is named, and the draft stays

#### Scenario: Stricter version

- **WHEN** an operator without that role publishes a draft that only adds a gate
- **THEN** it is published

#### Scenario: Auditor

- **WHEN** an auditor opens a draft
- **THEN** they see its content and its checks, and no action

### Requirement: Publications are recorded

The system SHALL show the difference to the version that the draft is based on before it is published, SHALL require a reason, and SHALL record who published it, when, why, and that difference.

#### Scenario: Process changed

- **WHEN** someone asks later why a gate disappeared
- **THEN** the record names the version, the person, the time, the reason and the removed gate

### Requirement: Versions from the portal can be retired

The system SHALL let an operator retire a version that was published in the portal, with a reason. No project SHALL be able to choose it afterwards. Projects that follow it and work that has started SHALL keep it, and a project for which it waits SHALL keep the version it has.

#### Scenario: Mistake

- **WHEN** an operator retires a version that no project follows
- **THEN** it is no longer offered to projects, and can still be read with who retired it and why

#### Scenario: Version from a file

- **WHEN** an operator tries to retire a version that a file defines
- **THEN** it is refused, and the answer says that the file decides

### Requirement: Signatures and releases can be edited

The system SHALL let an operator set in a draft which gates and scopes need signatures, and the rules for releases. A draft that drops a signature, an approver of releases, the audit pack or the rules for releases SHALL count as one with less control.

#### Scenario: Signature dropped

- **WHEN** an operator without the approver role `security` publishes a draft based on `regulated@1.0.0` in which a gate needs no signature any more
- **THEN** it is refused, and the gate is named

#### Scenario: Signature added

- **WHEN** an operator adds a signature to a gate of a draft based on `standard@1.2.0`
- **THEN** the draft and its text show it, and it does not count as less control
