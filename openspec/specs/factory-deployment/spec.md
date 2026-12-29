# factory-deployment Specification

## Purpose

Makes the factory installable on a single host, and upgradable there without losing or repeating work.

## Requirements

### Requirement: The factory is installed from one description

The system SHALL come with a description of a deployment that starts the database and all processes on a single host with rootless Podman, after the operator has provided the configuration, keys and credentials.

#### Scenario: First start

- **WHEN** an operator starts the deployment on a host with rootless Podman and the required settings
- **THEN** every process becomes ready, and an intent is worked on until its final state

#### Scenario: Missing secret

- **WHEN** a key or credential that a process needs is missing
- **THEN** that process does not become ready, and its log names what is missing

### Requirement: Rootless Podman is the supported container tool

The deployment SHALL support rootless Podman as its only container tool. The execution process SHALL create sandboxes through the Podman socket of the operator's own account, and no process of the factory SHALL run as root on the host.

#### Scenario: Socket and privileges

- **WHEN** the deployment runs and the containers of the processes are inspected
- **THEN** each process runs as the user who owns its secrets, none as root, and only the execution process has the Podman socket

### Requirement: A stopped worker finishes its runs

An agent worker that is asked to stop SHALL take no new run, and SHALL finish and report the runs that it has within a configurable time limit.

#### Scenario: Stop during a run

- **WHEN** a worker is asked to stop while it performs a run that ends within the limit
- **THEN** the result of that run is recorded with the same attempt, and the worker then ends

#### Scenario: Time limit reached

- **WHEN** a run is still going on at the time limit
- **THEN** the worker ends without reporting a result, and another worker takes the run over as a new attempt

#### Scenario: Idle worker

- **WHEN** a worker without runs is asked to stop
- **THEN** it ends without waiting for the limit

### Requirement: Upgrades keep running work

The system SHALL have an upgrade procedure that replaces all processes, after which all work that was in progress is finished or resumed.

#### Scenario: Upgrade under load

- **WHEN** the factory is upgraded while work items run and all runs end within the time limit
- **THEN** every work item reaches a final state or waits for a person, and no run needed a further attempt because of the upgrade

#### Scenario: Queued work

- **WHEN** runs wait for a worker during the upgrade
- **THEN** they start after it, with their first attempt

### Requirement: An upgrade leaves no workflow behind

The upgrade procedure SHALL replace the control plane only when no workflow is open, and SHALL otherwise leave the old release in place.

#### Scenario: Workflow opened at the last moment

- **WHEN** a decision of a person opens a workflow just before the old control plane stops
- **THEN** the old release finishes that workflow before the new one starts

#### Scenario: Workflow that does not end

- **WHEN** a workflow stays open beyond the time that the procedure waits
- **THEN** the procedure ends with an error that names the workflow, and the factory runs on with the old release

### Requirement: A restarted control plane continues its work

The deployment SHALL restart a control plane that ended unexpectedly, and the control plane SHALL then finish the workflows that it had open.

#### Scenario: Crash during a workflow

- **WHEN** the control plane is killed while it runs a workflow
- **THEN** it is started again without an action of a person, and completes that workflow

### Requirement: Agent workers can be scaled

The deployment SHALL allow several agent workers side by side, and SHALL let an operator change their number without stopping the other processes.

#### Scenario: More workers

- **WHEN** an operator raises the number of agent workers while work is queued
- **THEN** the new workers take runs, and each run is performed by one worker at a time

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

### Requirement: Control planes can be scaled

The deployment SHALL allow an operator to run several control planes side by side behind one address, with one as the default. While at least one of them is ready, the API and the web portal SHALL be available at that address, and the other processes SHALL reach a control plane.

#### Scenario: One control plane is killed

- **WHEN** two control planes run and one is killed and does not come back
- **THEN** new requests are answered by the other one, and work in progress goes on

#### Scenario: Default

- **WHEN** an operator starts the deployment without choosing a number
- **THEN** one control plane runs, without a proxy

#### Scenario: Upgrade with several control planes

- **WHEN** a factory with several control planes is upgraded with the upgrade procedure
- **THEN** all of them stop before the first one of the new release starts, and as many run afterwards as before
