# Spec Delta

## ADDED Requirements

### Requirement: The deployment isolates sandboxes

The deployment SHALL run sandboxes with a kernel of their own and SHALL NOT offer a setting to share that of the host. Preparing the deployment SHALL fail if a container started the way sandboxes are has the kernel of the host.

#### Scenario: Isolation is missing

- **WHEN** an operator prepares the deployment on a host without the runtime for isolated sandboxes
- **THEN** the preparation fails before it writes anything, and names what is missing

#### Scenario: Isolated sandbox

- **WHEN** a run of the deployment has a sandbox
- **THEN** the code in it does not see the kernel of the host

#### Scenario: Processes of the factory

- **WHEN** the deployment runs
- **THEN** its own processes and its database start as before, without the runtime of the sandboxes
