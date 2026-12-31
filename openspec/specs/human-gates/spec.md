# human-gates Specification

## Purpose

Puts people in control of the transitions whose risk requires it.

## Requirements

### Requirement: Gates pause the workflow

The system SHALL stop a work item after a stage for which the definition or the policy requires approval at the tier of the change, until people decide. The work item SHALL show that it awaits approval.

#### Scenario: Approval

- **WHEN** every required approver role has approved
- **THEN** the next stage starts, or the work item is done if there is none

#### Scenario: Tier below the gate

- **WHEN** a stage succeeds and no approver role is required at the tier of the change
- **THEN** the work goes on without a person

#### Scenario: Stage reports defects

- **WHEN** a stage with a gate reports defects
- **THEN** the work returns to the earlier stage and no gate opens

#### Scenario: Repeated event

- **WHEN** the same success of a stage is processed more than once
- **THEN** one gate opens

### Requirement: Approvers can request changes

The system SHALL return the work to the stage that the gate names when an approver requests changes. Every later run of the work item SHALL receive the comment, marked as the words of a person.

#### Scenario: Changes requested

- **WHEN** an approver requests changes with a comment
- **THEN** the work returns with the comment to the stage that produced what was rejected, and the stages after it run again

#### Scenario: Changes requested without a comment

- **WHEN** an approver requests changes without a comment
- **THEN** the decision is rejected and the gate stays open

### Requirement: Duties are separated

For a gate about a change, the system SHALL reject a decision by the requester of the work, by anyone who authored or committed a commit that people pushed to the branch of the change, and by anyone who does not have the approver role for which they decide. When the change holds commits that people pushed, it SHALL also reject a decision by an approver whose login on the platform it does not know. No configuration SHALL switch this off.

#### Scenario: Requester approves

- **WHEN** the requester approves their own change, also as an operator or with the approver role
- **THEN** the decision is rejected and the gate stays open

#### Scenario: Not an approver

- **WHEN** an API user without the approver role approves a gate or requests changes
- **THEN** the decision is rejected and the gate stays open

#### Scenario: Own commit

- **WHEN** a user with the required role approves a change that holds a commit they authored or committed on the branch
- **THEN** the decision is rejected and the gate stays open

#### Scenario: Unknown login

- **WHEN** an approver without a known platform login decides a change that holds commits that people pushed
- **THEN** the decision is rejected with the reason, and the gate stays open

#### Scenario: Only agents committed

- **WHEN** an approver without a known platform login decides a change whose commits all come from the factory
- **THEN** the decision is accepted as before

#### Scenario: Gate shows the authors

- **WHEN** a person looks at a gate whose change holds commits that people pushed
- **THEN** they see the authors and committers of those commits, including those that the platform could not link to an account

#### Scenario: Requester named in a definition

- **WHEN** a gate about a change asks for the approval of the requester, whatever the workflow definition says
- **THEN** the decision of the requester is rejected and the change goes no further

### Requirement: Decisions apply to one version

The system SHALL accept a decision only if it names the exact change that the gate is about. An approval SHALL count only for the gate it was given for.

#### Scenario: Outdated version

- **WHEN** a person approves and names another change than that of the gate
- **THEN** the decision is rejected and the gate stays open

#### Scenario: Change after approval

- **WHEN** work that was approved at a gate returns to an earlier stage and reaches that gate again
- **THEN** a new gate opens, and the earlier approvals do not count for it

### Requirement: Gates can need several approvers

The system SHALL pass a gate that requires several approver roles only when each of them has approved, each through a different person.

#### Scenario: One role missing

- **WHEN** one of two required roles has approved
- **THEN** the gate stays open and names the missing role

#### Scenario: One person with two roles

- **WHEN** a person who has both required roles approved for one of them and approves for the other
- **THEN** the second approval is rejected and the gate stays open

#### Scenario: One role requests changes

- **WHEN** one role has approved and another requests changes
- **THEN** the gate closes with that request

#### Scenario: Decisions at the same time

- **WHEN** the last two missing approvals arrive at the same moment
- **THEN** both are recorded and the work goes on once

### Requirement: Decided gates are final

The system SHALL reject every further decision on a gate that is decided or withdrawn, and SHALL say so.

#### Scenario: Late decision

- **WHEN** a person approves a gate for which another one has requested changes
- **THEN** the decision is rejected and nothing changes

### Requirement: Decisions are recorded for good

The system SHALL record for every decision the authenticated identity, the approver role, the time, the comment and the exact change it was about, and SHALL NOT allow the record to change.

#### Scenario: Look up a decision

- **WHEN** somebody reads a gate after its work item is done
- **THEN** it names the person, the role, the time and the approved change

#### Scenario: Approver leaves

- **WHEN** an approver is removed from the users after a decision
- **THEN** the record still names them

### Requirement: Gates show their evidence

The system SHALL attach the results that the decision rests on to a gate, each marked as passed or as needing attention, and SHALL keep them with the decision. They include the tier with its reasons, the latest report of each stage, and the findings of the latest verification of each stage, with those that a person accepted.

#### Scenario: Reports of the stages

- **WHEN** a gate opens after the Tester succeeded
- **THEN** its evidence holds the latest reports of the Coder and the Tester, and the tier with its reasons

#### Scenario: Open point

- **WHEN** a check that does not block has an open point, such as a file that was deleted, a binary file that cannot be reviewed as text, or a tier that an agent raised
- **THEN** the evidence names it as needing attention

#### Scenario: Evidence later

- **WHEN** later runs change the work after a gate was decided
- **THEN** the evidence of that gate stays as it was

#### Scenario: Findings that do not hold the change

- **WHEN** a gate opens for a change that deletes a test
- **THEN** its evidence names the finding as needing attention

#### Scenario: Accepted finding

- **WHEN** a gate opens for a change with an accepted finding
- **THEN** its evidence names the finding, who accepted it and why

### Requirement: Open gates can be listed

The system SHALL list to a person the open gates that they can decide now, with the work item, its repository and description, the stage, whether it is about a specification or a change, the tier of a change, the missing roles and the time they have been waiting since, oldest first.

#### Scenario: Not an approver

- **WHEN** a person is not an approver of a gate about a change, requested that work, or has already approved it
- **THEN** it is not in their list

#### Scenario: Own commit or unknown login

- **WHEN** the change of a gate holds commits that people pushed, and the person wrote one of them or has no known platform login
- **THEN** it is not in their list

#### Scenario: Read without deciding

- **WHEN** a person who may not decide a gate asks for the gates of a work item
- **THEN** they see them with evidence and decisions

#### Scenario: Specification

- **WHEN** a gate about a specification is open
- **THEN** it is in the list of the requester of the work and in no other

### Requirement: Cancelled work needs no decision

The system SHALL withdraw the open gate of a work item that is cancelled.

#### Scenario: Cancel while waiting

- **WHEN** a person cancels a work item that awaits approval
- **THEN** its gate is in no list and can no longer be decided

### Requirement: A gate says whether the reader may decide it

The system SHALL tell a person who reads a gate for which of its roles they can decide now or, if for none, the reason. The answer SHALL follow the same rules as the decision itself.

#### Scenario: May decide

- **WHEN** a person with a missing approver role reads an open gate about a change of somebody else's work
- **THEN** the gate names that role

#### Scenario: Requester reads the gate

- **WHEN** the requester reads the gate about a change of their own work
- **THEN** it names no role and says that somebody else must decide

#### Scenario: Auditor reads the gate

- **WHEN** an auditor reads an open gate
- **THEN** it names no role and says that the approver role is missing

#### Scenario: Specification

- **WHEN** a gate about a specification is open
- **THEN** it tells the requester that they can decide it, and everybody else that only the requester can

### Requirement: The requester decides about the specification

The system SHALL open a gate after every successful run of a specification stage, whatever the tier, and SHALL let only the requester of the work approve it or request changes. No approver role, and not the role of an operator, SHALL replace the requester.

#### Scenario: Requester approves

- **WHEN** the requester approves the specification of their own intent
- **THEN** the next stage starts, and the record names them as the approver

#### Scenario: Somebody else approves

- **WHEN** an operator or a code owner who did not submit the intent decides about its specification
- **THEN** the decision is rejected with the reason, and the gate stays open

#### Scenario: Requester is not available

- **WHEN** the requester does not decide
- **THEN** the work item keeps awaiting approval, and can be cancelled like any other work that awaits approval

### Requirement: Specification gates decide about one version

The system SHALL accept a decision about a specification only if it names the exact version that the gate is about. The gate SHALL show that version, and the record of the decision SHALL name it.

#### Scenario: Another version named

- **WHEN** the requester approves and names an earlier version than that of the gate
- **THEN** the decision is rejected and the gate stays open

#### Scenario: Look up the decision

- **WHEN** somebody reads the gate after the work item is done
- **THEN** it shows the approved version, the requester and the time

### Requirement: The policy sets the least approvals

Before a change is delivered or its work item is done, the system SHALL obtain the approval of every role that the policy version of its last assessment requires at its tier, whatever the workflow definition says. It SHALL ask for them at a gate after the last stage, together with the roles that the definition names there. A definition can ask for more approvals than the policy, and never for fewer.

#### Scenario: Definition without a gate

- **WHEN** the last stage of a definition without a gate succeeds with a change for which the policy requires `code-owner`
- **THEN** a gate opens after that stage, and the change goes no further until a code owner approves

#### Scenario: Definition asks for less

- **WHEN** the gate after the last stage names `code-owner`, and the policy also requires `security` at the tier of the change
- **THEN** the gate needs both roles

#### Scenario: Definition asks for more

- **WHEN** the gate after the last stage names a role that the policy does not require
- **THEN** the gate needs that role too

#### Scenario: Gate before the last stage

- **WHEN** a change was approved at a gate and later stages follow
- **THEN** the approvals that the policy requires are asked for again after the last stage

#### Scenario: Changes requested without a gate in the definition

- **WHEN** an approver requests changes at a gate that only the policy asked for
- **THEN** the work returns to the stage to which the definition returns feedback

#### Scenario: Nothing to deliver

- **WHEN** a work item is a review, or its last stage writes a specification
- **THEN** the policy asks for no approval

### Requirement: Risk classes and projects add approvals

The roles that a change needs SHALL include those that the policy requires for the risk class of its project, and those that the project itself adds, each from its tier on. The assessment SHALL keep them with the class.

#### Scenario: Stricter risk class

- **WHEN** the policy requires `code-owner` from tier 2 on, and from tier 1 on for the class `high`
- **THEN** a change of tier 1 waits for a code owner in a project of that class, and in no other

#### Scenario: Project asks for more

- **WHEN** a project adds the role `security` from tier 2 on, and the policy requires it from tier 3 on
- **THEN** a change of tier 2 in that project needs a security approver too

### Requirement: Gates can need signed approvals

For a gate that its workflow definition marks so, the system SHALL accept an approval only as a signature: with the password of the approver, entered for this decision. This SHALL apply to every role of the gate, also to those that the policy adds. The record SHALL say that the approval was signed and what it means, and no other gate SHALL change.

#### Scenario: Signed approval

- **WHEN** a code owner approves a gate that needs signatures and enters their password
- **THEN** the approval is recorded with their name, the role, the time, the exact change and the meaning of the signature

#### Scenario: Without a signature

- **WHEN** an approver approves such a gate with an API token, or without entering the password
- **THEN** the decision is rejected with the reason, and the gate stays open

#### Scenario: Changes requested

- **WHEN** an approver requests changes at such a gate
- **THEN** no signature is needed, and the work returns

#### Scenario: Specification

- **WHEN** the gate about a specification needs a signature
- **THEN** only the requester can sign it

#### Scenario: Work that started before

- **WHEN** a work item follows a workflow version without signatures, and its project chose one with them later
- **THEN** its gates need no signature
