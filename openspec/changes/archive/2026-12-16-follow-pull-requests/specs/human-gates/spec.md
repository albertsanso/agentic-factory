# Spec Delta

## MODIFIED Requirements

### Requirement: Duties are separated

The system SHALL reject a decision by the requester of the work, by anyone who authored or committed a commit that people pushed to the branch of the change, and by anyone who does not have the approver role for which they decide. When the change holds commits that people pushed, it SHALL also reject a decision by an approver whose login on the platform it does not know. No configuration SHALL switch this off.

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
