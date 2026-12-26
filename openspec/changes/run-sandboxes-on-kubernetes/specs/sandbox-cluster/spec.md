# Spec Delta

## Purpose

Lets sandboxes use the capacity of several machines without weakening what contains them.

## ADDED Requirements

### Requirement: Sandboxes are spread over nodes

The system SHALL be able to run sandboxes on any node of a cluster that offers the required isolation, and SHALL NOT need the execution process to be on that node.

#### Scenario: More work than one node holds

- **WHEN** one node has no room for a further sandbox and another has
- **THEN** the sandbox starts on the other node

#### Scenario: Node is lost

- **WHEN** a node with sandboxes goes down
- **THEN** their runs are treated like others whose sandbox is gone, and sandboxes on other nodes go on

### Requirement: The cluster does not weaken the boundary

The system SHALL refuse to start a sandbox on the cluster if the kernel isolation or the block of its network is not in effect.

#### Scenario: Node without isolation

- **WHEN** no node offers the required isolation
- **THEN** the run does not succeed, the reason is reported and no weaker sandbox starts

#### Scenario: Network rules without effect

- **WHEN** the cluster accepts network rules and does not enforce them
- **THEN** no repository is copied into a sandbox there

### Requirement: Both platforms behave the same

The system SHALL pass the same sandbox tests with local containers and on the cluster.

#### Scenario: Contract tests

- **WHEN** the sandbox tests run against either platform
- **THEN** all pass
