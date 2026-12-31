# Spec Delta

## ADDED Requirements

### Requirement: Scopes can need signed approvals

For an iteration whose workflow asks for signatures, the system SHALL accept the approval of a scope, and of a change of it, only as a signature with the password of the approver. Refusing SHALL need none.

#### Scenario: Approval without a signature

- **WHEN** a product owner approves such a scope without entering their password
- **THEN** it is rejected with the reason, and the iteration does not start

#### Scenario: Look up the approval

- **WHEN** a person reads the iteration after it started
- **THEN** it shows who signed the scope, in which role and when
