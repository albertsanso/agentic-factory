# Spec Delta

## MODIFIED Requirements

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
