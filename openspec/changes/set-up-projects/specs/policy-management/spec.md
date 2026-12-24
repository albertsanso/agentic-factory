# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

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
