# project-setup Specification

## Purpose

Lets teams adopt the factory with the degree of control that their product needs.

## Requirements

### Requirement: Projects bind repositories to settings

The system SHALL let an operator set up a project with a key, a name, a risk class, a workflow version, repositories, members and approvers, and optionally budgets and additional approvals. A repository SHALL belong to one project at most. The key SHALL NOT change afterwards.

#### Scenario: Repository taken

- **WHEN** an operator adds a repository that belongs to another project
- **THEN** it is refused, and the repository and that project are named

#### Scenario: Repository that is not configured

- **WHEN** an operator adds a repository that is not configured
- **THEN** it is refused, and the repository is named

#### Scenario: Two people change a project

- **WHEN** an operator saves a change to a project that somebody else changed after they had read it
- **THEN** it is refused, and nothing is overwritten

### Requirement: Work without a project belongs to the default project

The system SHALL treat every configured repository that no project names, and all work from before projects existed, as part of the default project. That project SHALL be open to every user, SHALL follow the highest version of the configured workflow and the default budgets, SHALL have no risk class, and SHALL NOT be changed through the setup.

#### Scenario: Upgrade

- **WHEN** a factory without projects is upgraded to a release with projects
- **THEN** every user sees the same work, and new work gets the same workflow, budgets and approvers as before

#### Scenario: New repository

- **WHEN** a repository is added to the configuration and no project names it
- **THEN** it belongs to the default project

### Requirement: Work stays in its project

The system SHALL record the project of a work item when it is submitted, and SHALL NOT change it afterwards.

#### Scenario: Repository moves

- **WHEN** a repository is moved to another project
- **THEN** new work of it belongs to the new project, and the work that exists stays where it is

### Requirement: Projects choose a template

The system SHALL bind a project to one version of a workflow template, and SHALL offer only versions that result in a change and whose definition file exists or that were published in the portal and not retired.

#### Scenario: New template version

- **WHEN** a newer version of the template is published
- **THEN** the project keeps its version until an operator upgrades it, and the project shows that a newer one exists

#### Scenario: Template changed

- **WHEN** an operator chooses another version or template
- **THEN** new work follows it, and work that has started keeps its version

#### Scenario: File removed

- **WHEN** the definition file of the version that a project uses is removed
- **THEN** the project keeps using it, and shows that it can no longer be chosen

#### Scenario: Coverage cannot be measured

- **WHEN** the chosen version requires a coverage, and the system has no settings to measure it for a repository of the project
- **THEN** the project is rejected, and the repository is named

#### Scenario: Version retired

- **WHEN** a version from the portal that a project uses is retired
- **THEN** the project keeps using it, and shows that it can no longer be chosen

### Requirement: Templates can be compared

The system SHALL describe each template version by its use, its stages, its human gates with the tiers from which they ask, and the checks that it enforces. For a risk class it SHALL show the approvals that apply together with those of the policy, and which versions cannot be chosen, with the reason.

#### Scenario: High risk class

- **WHEN** a person chooses a class that requires an approved specification
- **THEN** versions without a gate for the specification cannot be chosen, and the reason is shown

#### Scenario: No description

- **WHEN** a version says nothing about its use
- **THEN** it is shown with everything else, and that its use is not described

### Requirement: The risk class sets the floor

The system SHALL reject a project whose workflow version lacks a gate for the specification or a check that its risk class requires, and one whose class the active policy does not define. A project can add approvals; it SHALL NOT be able to remove one that the policy, the class or the workflow requires.

#### Scenario: Check missing

- **WHEN** the class requires the check `secrets` and no stage of the chosen version has it
- **THEN** the project is rejected, and the missing check is named

#### Scenario: Approval removed

- **WHEN** a project names `code-owner` from tier 3 on, and the policy requires it from tier 2 on for the class of the project
- **THEN** it is rejected, and the role with the lower tier is named

#### Scenario: Approval added

- **WHEN** a project requires a further role, or a role from a lower tier on
- **THEN** it is accepted, and applies to the next assessment

#### Scenario: No classes yet

- **WHEN** the active policy version defines no risk class
- **THEN** no project can be set up, and the answer says that a policy version with classes must be activated first

### Requirement: Weakening a project needs a security approver

The system SHALL let only an operator who also has the approver role `security` change the risk class of a project, take a repository out of it, allow automatic merging, raise its tier, or lower the share of merges that people review. Any operator SHALL be able to turn automatic merging off, lower its tier or raise the share.

#### Scenario: Lower class

- **WHEN** an operator without the approver role `security` changes the class of a project from `high` to `low`
- **THEN** it is refused, and the class stays

#### Scenario: Repository taken out

- **WHEN** an operator without the approver role `security` removes a repository from a project
- **THEN** it is refused, and the repository stays

#### Scenario: Automatic merging allowed

- **WHEN** an operator without the approver role `security` sets up or changes a project so that it allows automatic merging
- **THEN** it is refused, and people go on merging

#### Scenario: Automatic merging turned off

- **WHEN** an operator without the approver role `security` turns automatic merging off
- **THEN** it applies from the next merge on

### Requirement: Projects are separate

The system SHALL give requesters access to the default project and to the projects that they are a member of. Work items of other projects, everything that belongs to them, and those projects themselves SHALL be answered as if they did not exist, also for changes. Operators and auditors SHALL have access to every project.

#### Scenario: Outsider

- **WHEN** a requester who is not a member of a project asks for one of its work items, its changes, its cost or its gates, or tries to cancel it
- **THEN** the answer is the same as for a work item that does not exist, and nothing changes

#### Scenario: Lists

- **WHEN** a requester lists work items, open gates, repositories or projects
- **THEN** nothing of a project that they are not a member of is in the list or in a count

#### Scenario: Member removed

- **WHEN** a requester is removed from a project
- **THEN** their next request for its work is answered as for an outsider, also for work that they submitted

#### Scenario: Operator

- **WHEN** an operator who is not a member retries a blocked work item of a project
- **THEN** it is retried

### Requirement: Every gate has an approver

The system SHALL complete the setup of a project, or a change to it, only when each approver role that its workflow, the policy, its risk class or the project itself can require at any tier is assigned to at least one member who has that role in the user configuration. The requester of a specification is always known and is not assigned.

#### Scenario: Nobody named

- **WHEN** the policy requires `security` at tier 3 and no member is named for it
- **THEN** the setup cannot be completed, and the role is named with the tier from which it is required

#### Scenario: Member without the role

- **WHEN** a member is named for a role that the user configuration does not give them
- **THEN** it is refused, and the member and the role are named

#### Scenario: One person for two roles

- **WHEN** roles that are required together are assigned to too few different people
- **THEN** the setup says that such changes cannot be approved, and can still be completed

#### Scenario: Approver missing later

- **WHEN** another policy version or a removed user leaves a required role of a project without anybody
- **THEN** the project and the log name the role, and work that needs it waits

### Requirement: Changes of approvers apply to open gates

The system SHALL decide who may approve by the approvers that the project has at that moment. The roles that an open gate requires, and decisions that were made, SHALL stay.

#### Scenario: Approver replaced

- **WHEN** a project replaces the person for `code-owner` while a gate waits for that role
- **THEN** the new person can decide it, and the former one can no longer

### Requirement: Projects set their limits

The system SHALL apply the budgets of a project to its new work items.

#### Scenario: Budget changed

- **WHEN** the budget of a project changes
- **THEN** work items that have not made a model call yet get the new budget, and the others keep theirs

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

### Requirement: Projects can be read

The system SHALL show each project to those who have access to it, with its settings, its members and approvers, and what it lacks.

#### Scenario: Member

- **WHEN** a member opens their project
- **THEN** they see its workflow version, risk class, approvers and budgets, and no action that they may not take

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

The system SHALL switch a project to another template, another version of it, or another way to iterate only while none of its iterations is active or in review. A version that is published in the portal for a project with such an iteration SHALL wait, and SHALL apply once the iteration is closed and before the next one starts.

#### Scenario: Active iteration

- **WHEN** a person switches the template during an iteration
- **THEN** the switch is refused, and the end of the iteration is named as the earliest time

#### Scenario: Other settings

- **WHEN** an operator changes the members or budgets of a project during an iteration
- **THEN** the change is saved

#### Scenario: Published during an iteration

- **WHEN** an operator publishes a version for a project whose iteration is active
- **THEN** the iteration goes on with its version, the project shows the version that waits, and the next iteration starts with it

#### Scenario: Next iteration starts at once

- **WHEN** a person closes the iteration and starts the next one immediately
- **THEN** the next one follows the version that waited

#### Scenario: Project no longer fits

- **WHEN** the iteration is closed, and the project has nobody any more for an approver role that the waiting version requires
- **THEN** the project keeps its version, and shows the one that waits and the missing role

### Requirement: Releases have approvers

The system SHALL complete the setup of a project, or a change to it, only when each approver role that its workflow names for releases is assigned to at least one member who has that role. It SHALL say when no repository of the project delivers pull requests, as it can then have no releases.

#### Scenario: Nobody named

- **WHEN** the workflow names `qa-lead` for releases and no member has that role in the project
- **THEN** the setup cannot be completed, and the role is named

#### Scenario: No pull requests

- **WHEN** a project without a repository on the platform chooses a workflow with releases
- **THEN** it is accepted, and the setup says that nothing can be released

### Requirement: Signing roles have somebody who can sign

The system SHALL complete the setup only when each role that must sign is assigned to at least one member who can sign in with a password. If specifications must be signed, it SHALL name the members who may submit intents and cannot sign.

#### Scenario: Approver without a password

- **WHEN** the only member with the role `code-owner` has no password, and the workflow needs their signature
- **THEN** the setup cannot be completed, and the role and the member are named

#### Scenario: Requester without a password

- **WHEN** a member who submits intents has no password, and specifications must be signed
- **THEN** the setup can be completed, and says that the work of this member would wait at its specification

### Requirement: Projects choose what merges without a person

The system SHALL let a project allow automatic merging up to tier 0 or up to tier 1, with the share of merges that people review afterwards. A project that says nothing SHALL NOT have it. The system SHALL refuse it for a project without a member who can review, and for a workflow version that no change of that tier could be merged with. It SHALL warn about each repository of the project in which nothing can merge alone.

#### Scenario: New project

- **WHEN** a project is set up without this setting
- **THEN** people merge all its pull requests

#### Scenario: Workflow does not fit

- **WHEN** a project allows tier 1, and its workflow version has no stage that only judges
- **THEN** it is refused, and what is missing is named

#### Scenario: Nobody can review

- **WHEN** a project allows automatic merging and assigns `code-owner` to nobody
- **THEN** it is refused, and the role is named

#### Scenario: Repository without named checks

- **WHEN** a repository of the project names no checks that count
- **THEN** the setting is accepted with a warning that names the repository

#### Scenario: Client of an earlier release

- **WHEN** a change of a project does not mention the setting
- **THEN** the project keeps what it has
