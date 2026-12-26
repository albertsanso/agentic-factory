# Spec Delta

## MODIFIED Requirements

### Requirement: Privileges stay separate

The deployment SHALL give each process only the secrets that it needs: container platform access only to the execution process, model credentials only to the LLM gateway, credentials of external tool servers only to the tool gateway, and the database password, API users and GitHub App key only to the control plane. Each process SHALL get no private key but its own.

#### Scenario: Compromised worker

- **WHEN** the environment and the files of an agent worker are inspected
- **THEN** they contain its own private key and none of these secrets

#### Scenario: Credential of a tool server

- **WHEN** a credential of an external tool server is configured and the environment and files of the other processes are inspected
- **THEN** none of them contains it

### Requirement: The network keeps processes apart

The deployment SHALL make the database reachable only from the control plane, the execution process only from the control plane and the tool gateway, and the internet only from the control plane, the LLM gateway and the execution process, and from the tool gateway only if the operator chose to use external tool servers. It SHALL publish only the API of the control plane, by default on the local machine only.

#### Scenario: Worker on the network

- **WHEN** a program in the container of an agent worker tries to reach the database, the execution process or the internet
- **THEN** it cannot connect

#### Scenario: Tool gateway without external servers

- **WHEN** the deployment runs with its default settings and a program in the container of the tool gateway tries to reach the internet
- **THEN** it cannot connect

#### Scenario: Access from another machine

- **WHEN** another machine connects to the host with the default settings
- **THEN** it reaches no process of the factory
