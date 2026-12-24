# Spec Delta

## ADDED Requirements

### Requirement: Risk classes and projects add approvals

The roles that a change needs SHALL include those that the policy requires for the risk class of its project, and those that the project itself adds, each from its tier on. The assessment SHALL keep them with the class.

#### Scenario: Stricter risk class

- **WHEN** the policy requires `code-owner` from tier 2 on, and from tier 1 on for the class `high`
- **THEN** a change of tier 1 waits for a code owner in a project of that class, and in no other

#### Scenario: Project asks for more

- **WHEN** a project adds the role `security` from tier 2 on, and the policy requires it from tier 3 on
- **THEN** a change of tier 2 in that project needs a security approver too
