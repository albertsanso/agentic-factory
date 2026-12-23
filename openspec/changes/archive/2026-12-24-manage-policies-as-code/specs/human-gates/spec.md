# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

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
