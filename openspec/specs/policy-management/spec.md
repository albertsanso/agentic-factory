# policy-management Specification

## Purpose

Lets the people responsible for policy change it safely, without a platform release.

## Requirements

### Requirement: Policies are versioned files

The system SHALL read each version of the policy about changes from a configuration folder of its own, with its risk rules, the approver roles that each tier requires, and its examples. It publishes a version when it first starts with its folder. A published version SHALL NOT change.

#### Scenario: Changed content

- **WHEN** a rule, an approval or an example of a published version is changed in its files
- **THEN** the system does not start, and says that this version is published and a change needs a new one

#### Scenario: Only comments changed

- **WHEN** only comments or formatting in the files of a published version change
- **THEN** the system starts

#### Scenario: Folder removed

- **WHEN** the folder of a published version is removed
- **THEN** the version stays known, and stays active if it was

#### Scenario: No version at all

- **WHEN** the system starts without any published version or folder
- **THEN** it does not start, and names the directory

### Requirement: Decisions name their policy version

The system SHALL record with every risk assessment the version that it followed, and SHALL show it with the assessment, with a gate that rests on it and in the provenance of the work item.

#### Scenario: Policy changed later

- **WHEN** another version is activated after a decision
- **THEN** the decision still names the version that applied, and the content of that version can be read

#### Scenario: Assessment from before policies had versions

- **WHEN** somebody looks at an assessment that was made before this capability existed
- **THEN** it is shown as before, and says that the version is not known

### Requirement: Policies are tested before they are published

Each version SHALL hold examples of changes with the tier and the approver roles that it is meant to give them. The system SHALL NOT start with a new version that gives another result for one of its examples.

#### Scenario: Example fails

- **WHEN** an example expects tier 3 and the rules of its version give tier 2
- **THEN** the system does not start, publishes nothing, and names the version, the example, and the expected and actual result

#### Scenario: No examples

- **WHEN** a version has no example
- **THEN** it is rejected like an invalid one

### Requirement: Mandatory rules hold in every version

The system SHALL reject a version that does not give tier 3 to every CI, infrastructure, policy and ownership file that the system names as protected, or that requires no approver role at tier 3. No configuration SHALL change these mandatory rules.

#### Scenario: Policy opens a hole

- **WHEN** a new version leaves out a protected path or gives it a lower tier
- **THEN** it is rejected, and the missing path is named

#### Scenario: Nobody asked at tier 3

- **WHEN** a new version requires no approver role at tier 3
- **THEN** it is rejected with that reason

#### Scenario: Stricter version

- **WHEN** a new version gives more paths tier 3 or requires more roles
- **THEN** it is accepted

### Requirement: Differences are shown before a version applies

The system SHALL compare a published version with the active one, on the examples of both and on the latest assessed change of each of the most recent work items. It SHALL name each example and, to those who may see it, each work item whose tier or required roles would differ, with both results, and SHALL mark those that would get less scrutiny. The comparison SHALL change nothing.

#### Scenario: Weaker for past work

- **WHEN** a version would have given the change of a past work item tier 1 instead of 2
- **THEN** the comparison names the work item with both tiers and roles, and marks it as weaker

#### Scenario: No difference

- **WHEN** a version gives the same results for everything compared
- **THEN** the comparison says how many examples and work items were compared, and lists none

#### Scenario: Raised by an agent

- **WHEN** an agent had raised the tier of a past change
- **THEN** both versions are compared by their rules alone, and the comparison says so

### Requirement: Only security approvers activate a version

The system SHALL apply a published version only after a person with the approver role `security` activated it. The activation SHALL give a reason and name the version that was active in the comparison. No other role, and not that of an operator, SHALL replace it. If no version is active when the system starts, the highest published one SHALL become active.

#### Scenario: New version on disk

- **WHEN** a folder with a higher version is added and the system restarts
- **THEN** the version is published, and the earlier one stays active

#### Scenario: Operator without the role

- **WHEN** an operator who does not have the approver role `security` activates a version
- **THEN** it is refused, and nothing changes

#### Scenario: Another version was activated meanwhile

- **WHEN** a person activates a version and names an active version that is no longer the active one
- **THEN** it is refused, and the person is told which version is active

#### Scenario: Back to an earlier version

- **WHEN** a security approver activates a version that was active before
- **THEN** it applies again, without a restart

#### Scenario: First start

- **WHEN** the system starts for the first time with the versions 1.0.0 and 1.1.0
- **THEN** 1.1.0 is active, and the record says that the system activated it

### Requirement: An active version applies to the next assessment

The system SHALL use the active version for every assessment made after the activation, also for work that has started. Assessments that exist and gates that are open SHALL keep the version and the roles that they have.

#### Scenario: Work in progress

- **WHEN** a stricter version is activated while a work item runs
- **THEN** the next stage of that work item that succeeds is assessed with the stricter version

#### Scenario: Open gate

- **WHEN** a version is activated while a gate is open
- **THEN** the gate still needs the roles that it named when it opened

### Requirement: Missing decisions deny

The system SHALL NOT let a change go on to its next stage or its delivery when no policy decision can be obtained for it.

#### Scenario: Policy cannot be evaluated

- **WHEN** the active version cannot be read or evaluated after a stage succeeded
- **THEN** no stage starts, no change is delivered, and the work item is blocked with the reason

#### Scenario: Policy works again

- **WHEN** the cause is gone and a person retries the blocked work item
- **THEN** its stage runs again and is assessed

### Requirement: Policies can be read

The system SHALL show every user of the API the published versions with their content, which one is active, and each activation with the person, the time and the reason.

#### Scenario: Security officer reads the policy

- **WHEN** a person asks for a version
- **THEN** they get its rules, required approvals and examples, and the mandatory rules that hold besides

### Requirement: Risk classes are part of the policy

The system SHALL let a policy version define risk classes. A class can require approver roles from a lower tier on or in addition, an approved specification, and checks of the factory. It SHALL NOT take anything away from what the version requires of every change. A version without classes is valid.

#### Scenario: Class asks for less

- **WHEN** a version requires `code-owner` from tier 2 on, and one of its classes names `code-owner` from tier 3 on
- **THEN** the version is rejected, and the class and the role are named

#### Scenario: Example for a class

- **WHEN** an example of a version names a risk class
- **THEN** it is tested with what that class requires

#### Scenario: Class that is not known

- **WHEN** an example names a class that its version does not define
- **THEN** the version is rejected, and the example is named

### Requirement: Classes in use stay defined

The system SHALL refuse to activate a policy version that does not define the risk class of an existing project.

#### Scenario: Class left out

- **WHEN** a security approver activates a version without the class `high`, and a project has that class
- **THEN** it is refused, the class is named, and the earlier version stays active

### Requirement: Comparisons respect projects

The comparison of policy versions SHALL judge each work item by the risk class that its assessment had. It SHALL name work items only to operators, auditors and people with the approver role `security`, and to others only their number.

#### Scenario: Requester compares

- **WHEN** a requester without the approver role `security` asks for a comparison
- **THEN** they get the examples that differ and how many work items would, and no work item is named
