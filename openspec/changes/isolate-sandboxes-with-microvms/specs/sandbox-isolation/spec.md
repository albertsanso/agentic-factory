# Spec Delta

## Purpose

Contains generated code even when it exploits a vulnerability in the operating system.

## ADDED Requirements

### Requirement: Sandboxes do not share the host kernel

The system SHALL run generated code behind a boundary other than the kernel of the host.

#### Scenario: Kernel visible to the code

- **WHEN** code in a sandbox reads the kernel version
- **THEN** it does not see the kernel of the host

### Requirement: Strong isolation is not optional

The system SHALL refuse to start a sandbox if the required isolation is not available.

#### Scenario: Node without isolation

- **WHEN** no node offers the required isolation
- **THEN** the run fails with that reason and no weaker sandbox starts

### Requirement: Both platforms behave the same

The system SHALL pass the same sandbox tests with local containers and on the cluster.

#### Scenario: Contract tests

- **WHEN** the sandbox tests run against either platform
- **THEN** all pass, apart from those for kernel isolation
