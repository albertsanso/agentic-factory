# Spec Delta

## MODIFIED Requirements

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

## ADDED Requirements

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
