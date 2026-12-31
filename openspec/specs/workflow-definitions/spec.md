# workflow-definitions Specification

## Purpose

Makes the delivery process versioned configuration that can change without a platform release.

## Requirements

### Requirement: Workflows come from configuration

The system SHALL read workflow definitions with stages, agent roles and limits from versioned configuration files, and SHALL also accept versions that a person publishes in the portal. A version from a file is published when the system first starts with its file.

#### Scenario: New stage

- **WHEN** a definition with an extra stage is published as a new version
- **THEN** new work items run that stage without a change to the platform

#### Scenario: Other limit

- **WHEN** a new version allows a different number of rework rounds
- **THEN** new work items are blocked after that number of rounds

#### Scenario: Unchanged process

- **WHEN** the system runs with the definitions that ship with it
- **THEN** the Analyst specifies, the requester approves the specification, the Coder implements, the Tester verifies, the factory checks the change, the Reviewer and the Security agent review it, defects and unmet criteria return to the Coder for at most 3 rounds in all, feedback from the pull request returns to the Coder, and a code owner approves the result from tier 2 on, together with security at tier 3

#### Scenario: Version from the portal

- **WHEN** an operator publishes a version in the portal and the system restarts
- **THEN** the version is still there, without a file, and the projects that follow it keep it

### Requirement: New work uses the highest version

The system SHALL start new work items with the highest version of the configured workflow among the definition files: one workflow is configured for intents, one for reviews of pull requests, one for requests for tests and one for diagnoses of failed builds. An intent to a project that was set up SHALL start with the version that the project chose instead. It SHALL compare versions by number, not as text.

#### Scenario: Several versions

- **WHEN** the files define the versions 1.9.0 and 1.10.0 of the configured workflow
- **THEN** new work items start with 1.10.0

#### Scenario: Return to an earlier version

- **WHEN** the file of the highest version is removed and the system restarts
- **THEN** new work items start with the highest version that is left

#### Scenario: Configured workflow is missing

- **WHEN** no file defines the workflow that is configured for intents
- **THEN** the system does not start, and names the workflow and the directory

#### Scenario: Workflow for reviews

- **WHEN** a review of a pull request is requested and the files define the workflows `simple` and `review`
- **THEN** its work item starts with the highest version of `review`, and new intents still start with `simple`

#### Scenario: No workflow for reviews

- **WHEN** no file defines the workflow that is configured for reviews
- **THEN** the system starts, its log says that reviews are not available, and a request for one is refused with that reason

#### Scenario: Workflow for tests

- **WHEN** tests are requested and the files define the workflows `simple` and `tests`
- **THEN** the work item starts with the highest version of `tests`, and new intents still start with `simple`

#### Scenario: No workflow for tests

- **WHEN** no file defines the workflow that is configured for requests for tests
- **THEN** the system starts, its log says that tests cannot be requested, and a request is refused with that reason

#### Scenario: Project with its own version

- **WHEN** a project chose `simple@1.2.0` and the files also define `simple@2.0.0`
- **THEN** an intent to a repository of that project starts with 1.2.0, and one to the default project with 2.0.0

#### Scenario: Higher version from the portal

- **WHEN** the files define `simple@2.0.0`, and an operator publishes `simple@2.0.1000` in the portal
- **THEN** intents of the default project still start with 2.0.0

#### Scenario: No workflow for diagnoses

- **WHEN** no file defines the workflow that is configured for diagnoses, and no repository is watched
- **THEN** the system starts, its log says that failed builds cannot be diagnosed, and a request is refused with that reason

### Requirement: Invalid definitions are rejected

The system SHALL NOT start with an invalid definition, and SHALL name the file and, if one is concerned, the stage. A definition is invalid if it names an unknown agent role, repeats a stage, has no stages, returns defects to a stage that is not earlier, has a gate without approvers or with a malformed role or tier, returns requested changes to a later or unknown stage, or has a malformed name, version or limit. It SHALL publish none of the definitions then.

#### Scenario: Unknown role

- **WHEN** a definition names an agent role that is not configured
- **THEN** it is rejected with the file and the stage, and no work starts with it

#### Scenario: Repeated stage

- **WHEN** a definition uses the same stage ID twice
- **THEN** it is rejected with the file and the stage

#### Scenario: Gate that returns forward

- **WHEN** a gate returns requested changes to a stage after its own
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Gate without approvers

- **WHEN** a gate names no approver role
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Valid and invalid files together

- **WHEN** one of two new definitions is invalid
- **THEN** neither is published

### Requirement: Unknown settings are rejected

The system SHALL reject a definition with a setting that it does not support, so that nobody relies on a rule that is not applied.

#### Scenario: Gate that is not supported

- **WHEN** a gate of a definition has a setting that the system does not know, such as one that switches off the separation of duties
- **THEN** the definition is rejected with the file, the stage and the setting

### Requirement: Published versions do not change

The system SHALL reject a definition that reuses a published version with different content, and a version that two files define.

#### Scenario: Changed content

- **WHEN** the stages, roles, limits or gates of a published version are changed in its file
- **THEN** the system does not start, and says that this version is published and a change needs a new one

#### Scenario: Same content

- **WHEN** only comments or formatting in the file of a published version change
- **THEN** it is accepted

#### Scenario: Version defined twice

- **WHEN** two files define the same version of the same workflow
- **THEN** it is rejected with both files

### Requirement: Running work keeps its version

The system SHALL finish each work item with the workflow version it started with, including after a person answers, retries or resumes it.

#### Scenario: Version changes meanwhile

- **WHEN** a new version is published while a work item runs
- **THEN** that work item continues with the old version

#### Scenario: File removed meanwhile

- **WHEN** the file of a version is removed while a work item that started with it runs
- **THEN** that work item still finishes with that version

#### Scenario: Retry after a new version

- **WHEN** a work item is blocked, a new version is published, and a person retries the work item
- **THEN** the blocked stage runs again and the rest of the old version follows

#### Scenario: Work from before versions were recorded

- **WHEN** the system is upgraded while a work item that recorded no version is unfinished
- **THEN** it finishes with the workflow that was built in before

### Requirement: The version of a work item is visible

The system SHALL show the name and version of the workflow with each work item.

#### Scenario: Look up a work item

- **WHEN** a person reads a work item that started with version 1.0.0 of the workflow `simple`
- **THEN** the answer contains `simple@1.0.0`, also after a newer version was published

### Requirement: Stages can have a gate

The system SHALL let a definition set a gate after a stage, with the approver roles, the lowest tier from which each is required, and the stage to which requested changes return. These roles add to those that the policy requires.

#### Scenario: Role from a tier on

- **WHEN** a gate requires `code-owner` from tier 2 and `security` from tier 3 on, and the policy requires no more
- **THEN** tier 1 asks nobody, tier 2 asks the code owner, and tier 3 asks both

#### Scenario: Process without approvals

- **WHEN** the highest version of the configured workflow has no gate
- **THEN** new work asks only the people that the policy requires at the tier of the change, and nobody below those tiers

#### Scenario: Role that nobody has

- **WHEN** the system starts with a gate or an active policy that requires a role that no API user has
- **THEN** it starts, and its log names the role with the workflow and the stage, or with the policy version

### Requirement: Stages can have exit criteria

The system SHALL let a definition set exit criteria for a stage: the checks to run, the lowest severity of a finding that holds the stage, and a minimum coverage of the changed files. The criteria SHALL be evaluated after the agent of the stage succeeded and before its gate opens.

#### Scenario: Criteria before the gate

- **WHEN** a stage with exit criteria and a gate succeeds but its criteria are not met
- **THEN** no gate opens and nobody is asked

#### Scenario: Stage without criteria

- **WHEN** a stage has no exit criteria, as in the versions 1.0.0 and 1.1.0 of the workflow `simple`
- **THEN** the work goes on after the stage without a check, as before

### Requirement: Exit criteria are validated

The system SHALL reject a definition whose exit criteria name an unknown check or severity, set a minimum coverage that is not a percentage, or belong to a stage that names no stage to return to. It SHALL treat it like any other invalid definition.

#### Scenario: Unknown check

- **WHEN** the exit criteria of a stage name a check that the system does not have
- **THEN** the system does not start, and names the file, the stage and the check

#### Scenario: Nothing to return to

- **WHEN** a stage has exit criteria but no rework stage
- **THEN** the definition is rejected with the file and the stage

### Requirement: Definitions say what they result in

The system SHALL let a definition say whether its result is a change, a review of a pull request or a diagnosis of a failed build. A definition that says nothing SHALL result in a change. Intents SHALL use only workflows that result in a change, requests for a review only those that result in a review, and diagnoses only those that result in a diagnosis.

#### Scenario: Definition from before

- **WHEN** a definition that was published before results could be named is read again
- **THEN** it is the same version with the same content, and results in a change

#### Scenario: Wrong kind configured

- **WHEN** the workflow configured for reviews results in a change, or the one for intents in a review
- **THEN** the system does not start, and names the workflow and the setting

#### Scenario: Wrong kind for diagnoses

- **WHEN** the workflow configured for diagnoses results in a review
- **THEN** the system does not start, and names the workflow and the setting

### Requirement: Definitions of reviews are validated

The system SHALL reject a definition that results in a review or a diagnosis and has a stage with rework, exit criteria or a gate, or a stage whose agent keeps its changes. A definition that results in a diagnosis SHALL have exactly one stage, whose agent produces a diagnosis. The system SHALL treat a violation like any other invalid definition.

#### Scenario: Review with rework

- **WHEN** a stage of a definition that results in a review names a stage to return to
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Agent that keeps its changes

- **WHEN** a definition that results in a review has a stage whose agent keeps its changes, such as `coder`
- **THEN** the system does not start, and names the file, the stage and the agent

#### Scenario: Agent that writes no diagnosis

- **WHEN** the stage of a definition that results in a diagnosis has an agent that produces a report
- **THEN** the system does not start, and names the file, the stage and the agent

### Requirement: The workflow for tests holds work to test code

The system SHALL NOT start if the workflow that is configured for requests for tests can deliver a change that was not held to test code: if it does not result in a change, if no stage requires that only test code changed, or if an agent of a later stage keeps its changes. It SHALL name the workflow, the setting and the problem.

#### Scenario: No such check

- **WHEN** the workflow configured for tests is `simple`
- **THEN** the system does not start, and says that no stage of it requires the check `test-only`

#### Scenario: Agent after the check

- **WHEN** a stage after the one with the check has an agent that keeps its changes
- **THEN** the system does not start, and names the stage and the agent

### Requirement: The requester can be an approver of a specification

The system SHALL know `requester` as a built-in approver, who is the person that submitted the intent of the work item. It SHALL accept it only as the single approver, from tier 0, of a gate after the first stage, whose agent writes a specification and has its changes discarded. A stage whose agent writes a specification SHALL need this gate. It SHALL treat a violation like any other invalid definition.

#### Scenario: Requester on a code gate

- **WHEN** a definition names `requester` as an approver after a stage whose agent writes no specification
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Specification without a gate

- **WHEN** a definition has a stage whose agent writes a specification, and no gate for the requester after it
- **THEN** the system does not start, and names the file and the stage

#### Scenario: Requester among other roles

- **WHEN** a gate names `requester` together with another role, or from a tier above 0
- **THEN** the system does not start, and names the file and the stage

#### Scenario: User with that approver role

- **WHEN** the configuration of the API users gives somebody the approver role `requester`
- **THEN** the system does not start, and says that this name is reserved

### Requirement: Definitions name where feedback returns

The system SHALL let a definition that results in a change name the stage to which feedback from the pull request returns. A definition that names none SHALL return it to its first stage.

#### Scenario: Definition from before

- **WHEN** a definition that was published before this setting existed is read again
- **THEN** it is the same version with the same content, and feedback returns to its first stage

#### Scenario: Unknown stage

- **WHEN** a definition names a stage for feedback that it does not have
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Definition of a review

- **WHEN** a definition that results in a review names a stage for feedback
- **THEN** the system does not start, and names the file and the setting

### Requirement: Definitions can be described

The system SHALL let a definition say in its file what it is for, and SHALL show this with the version. The description is not part of what is published: changing it SHALL NOT need a new version.

#### Scenario: Description changed

- **WHEN** only the description in the file of a published version changes
- **THEN** the system starts, and shows the new description

#### Scenario: No description

- **WHEN** a definition has no description
- **THEN** it is valid, and is shown by its name, its version and its stages

### Requirement: A stage can run the tasks of a plan

A definition SHALL be able to say that a stage runs the tasks of the plan from the stage before it, and how many of them at most at the same time.

#### Scenario: Limit of a definition

- **WHEN** a stage runs tasks with a limit of 2
- **THEN** no more than two tasks of one work item run at the same time

#### Scenario: Definition without tasks

- **WHEN** a definition has no stage with tasks
- **THEN** its stages run one after the other with one agent each, as before

### Requirement: Stages with tasks are validated

The system SHALL NOT start with a definition in which a planning stage and a stage with tasks do not follow each other directly, either occurs twice, the stage with tasks is the last one, the limit is not from 1 to 8, or a stage or feedback from after the plan returns to the planning stage or before it. It SHALL name the file and the stage.

#### Scenario: Tasks without a plan

- **WHEN** the stage before one with tasks does not write a plan
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Nothing verifies the tasks

- **WHEN** the stage with tasks is the last one
- **THEN** the definition is rejected with the file and the stage

#### Scenario: Return to the plan

- **WHEN** a later stage returns defects to the planning stage, or `feedback-to` names it or is left out
- **THEN** the definition is rejected with the file and the setting

### Requirement: A workflow with planning is shipped

The system SHALL ship a workflow `planned` in which a Planner splits the approved specification, tasks are implemented in parallel, and the combined change is tested, reviewed and approved as in `simple`. It SHALL NOT be used unless an installation or a project chooses it.

#### Scenario: Upgrade

- **WHEN** an installation is upgraded and nobody chooses the workflow
- **THEN** new work follows the same workflow as before, without a Planner

#### Scenario: Chosen by a project

- **WHEN** a project chooses `planned@1.0.0`
- **THEN** its new work is planned, and work that has started keeps its workflow

### Requirement: Definitions can govern iterations

The system SHALL let a definition that results in a change say whether projects that choose it must work in iterations, which approver roles approve the scope of one, and which approve a change of that scope. A definition that says nothing SHALL leave the choice to the project and ask nobody. A definition that names approvers of the scope and none of its changes SHALL have the same approve both.

#### Scenario: Definition from before

- **WHEN** a definition that was published before iterations existed is read again
- **THEN** it is the same version with the same content, and projects choose freely

#### Scenario: Requester as approver

- **WHEN** a definition names `requester` as an approver of the scope
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Definition of a review

- **WHEN** a definition that results in a review has settings for iterations
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Required without a specification

- **WHEN** a definition requires iterations and has no stage that writes a specification
- **THEN** the system does not start, and names the file

#### Scenario: Shipped version

- **WHEN** a project with iterations chooses `standard@1.1.0`
- **THEN** a `product-owner` approves the scope and its changes, and its stages and gates are those of `standard@1.0.0`

### Requirement: Numbers of portal versions are separate

The system SHALL number versions published in the portal itself, in a range that definition files cannot use, so that a version that arrives in a file never has the number of one from the portal.

#### Scenario: Upgrade brings a new version

- **WHEN** an operator published a version based on `simple@2.0.0`, and a later release of the factory ships a file for `simple@2.0.1` or `simple@2.1.0`
- **THEN** the system starts, and all versions exist next to each other

#### Scenario: File in the reserved range

- **WHEN** a new file has a version number of the range for the portal
- **THEN** the system does not start, and names the file and the range

### Requirement: Agents of portal versions can disappear

The system SHALL start when the agents that are configured no longer fit a version from the portal. No project SHALL be able to choose that version then, and the system SHALL name the reason and the projects that follow it.

#### Scenario: Role removed

- **WHEN** the system starts without the folder of an agent role that only a portal version names
- **THEN** it starts, the version cannot be chosen, and the log names the role, the version and each project that follows it

### Requirement: Definitions can ask for signatures

The system SHALL let a definition say for each gate, for the scopes of iterations and for releases that approvals must be signed. A definition that does not say so SHALL need no signature.

#### Scenario: Definition from before

- **WHEN** a definition that was published before signatures existed is read again
- **THEN** it is the same version with the same content, and its gates need no signature

#### Scenario: Signature without approvers

- **WHEN** a definition asks for signatures of scopes and names no approver of them
- **THEN** the system does not start, and names the file and the setting

### Requirement: Definitions can govern releases

The system SHALL let a definition that results in a change and has a specification stage say which approver roles sign off a release, whether they sign, and whether an audit pack is made. Projects that follow a definition without these rules SHALL have no releases.

#### Scenario: No specification

- **WHEN** a definition has rules for releases and no stage that writes a specification
- **THEN** the system does not start, and names the file, as nothing would say what the tests must cover

#### Scenario: Requester as approver

- **WHEN** a definition names `requester`, or nobody, as approver of releases
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Definition of a review

- **WHEN** a definition that results in a review or a diagnosis has rules for releases
- **THEN** the system does not start, and names the file and the setting

### Requirement: Workflows with releases are shipped

The system SHALL ship `standard@1.2.0`, with the stages, gates and iterations of `standard@1.1.0` and releases that a `release-manager` approves without a signature. It SHALL ship `regulated@1.0.0`, which plans work and runs tasks in parallel, requires iterations, asks a code owner at every tier, and needs signatures for the specification, the scope of an iteration, each change, and each release by a `release-manager` and a `qa-lead`, with an audit pack.

#### Scenario: Harmless change

- **WHEN** a change of tier 0 in a project with `regulated@1.0.0` passed its last stage
- **THEN** it waits for the signature of a code owner

#### Scenario: Project with Standard

- **WHEN** a project follows `standard@1.1.0` and the system is upgraded
- **THEN** the project keeps its version and has no releases until an operator chooses 1.2.0

#### Scenario: Default project

- **WHEN** new work of the default project follows `standard@1.2.0`
- **THEN** it goes through the same stages and gates as before, and nobody is asked for a release
