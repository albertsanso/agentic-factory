# Spec Delta

## Purpose

Makes the factory installable and upgradable in a repeatable way.

## ADDED Requirements

### Requirement: Upgrades keep running work

The system SHALL finish or resume all work in progress across an upgrade.

#### Scenario: Upgrade under load

- **WHEN** all processes are upgraded one after the other while work items run
- **THEN** every work item reaches a final state and none runs a stage twice without need

### Requirement: The control plane can be replicated

The system SHALL support several control plane replicas, and SHALL recover the workflows of a replica that does not come back.

#### Scenario: Replica removed

- **WHEN** a replica is removed for good while it runs a workflow
- **THEN** another replica completes that workflow

### Requirement: Privileges stay separate

The deployment SHALL give access to the container platform only to the execution process and model credentials only to the LLM gateway.

#### Scenario: Compromised worker

- **WHEN** an agent worker's environment is inspected
- **THEN** it contains neither of them
