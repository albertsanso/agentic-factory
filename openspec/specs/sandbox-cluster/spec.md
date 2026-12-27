# sandbox-cluster Specification

## Purpose

Lets sandboxes use the capacity of several machines without weakening what contains them.

## Requirements

### Requirement: The platform of sandboxes is an explicit choice

The system SHALL run sandboxes with the local container tool unless a setting of the execution process names the cluster, and SHALL NOT fall back from one platform to the other.

#### Scenario: Nothing is set

- **WHEN** the execution process starts without that setting
- **THEN** its sandboxes are local containers, as before

#### Scenario: Cluster cannot be reached

- **WHEN** the cluster is chosen and does not answer
- **THEN** the execution process reports that it is not ready, and no sandbox starts on its own machine

#### Scenario: Shared kernel on a cluster

- **WHEN** the cluster is chosen together with sandboxes that share the kernel
- **THEN** the execution process does not start, and the error names both settings

### Requirement: Sandboxes are spread over nodes

The system SHALL be able to run sandboxes on any node of a cluster that offers the required isolation, and SHALL NOT need the execution process to be on that node.

#### Scenario: More work than one node holds

- **WHEN** one node has no room for a further sandbox and another has
- **THEN** the sandbox starts on the other node

#### Scenario: No node has room

- **WHEN** no node has room for a sandbox within the time allowed for its start
- **THEN** the start fails with the reason that the cluster gives, and nothing of the sandbox is left to start later

#### Scenario: Node is lost

- **WHEN** a node with sandboxes goes down
- **THEN** their runs are treated like others whose sandbox is gone, and sandboxes on other nodes go on

### Requirement: The cluster does not weaken the boundary

The system SHALL refuse to start a sandbox on the cluster if the kernel isolation or the block of its network is not in effect, and SHALL check both in each sandbox before anything of the repository enters it.

#### Scenario: Node without isolation

- **WHEN** no node offers the required isolation
- **THEN** the run does not succeed, the reason is reported and no weaker sandbox starts

#### Scenario: Runtime class without effect

- **WHEN** the runtime class exists and starts an ordinary container
- **THEN** the sandbox is removed before the repository is copied into it, and the error says that it has the kernel of its node

#### Scenario: Sandbox without a list of hosts has a network

- **WHEN** a sandbox whose repository lists no hosts turns out to have a way to any address outside itself
- **THEN** it is removed before the repository is copied into it

#### Scenario: Network rules without effect

- **WHEN** the cluster accepts network rules and does not enforce them
- **THEN** no repository is copied into a sandbox there

#### Scenario: Node reachable from a sandbox

- **WHEN** a sandbox whose repository lists hosts can open a connection to its own node
- **THEN** it is removed before the repository is copied into it, and the error names the node as the reason

### Requirement: Incomplete output is not taken for a result

The system SHALL report the result of a command in a sandbox on the cluster only if it received all of the output up to the end of that command, apart from what it leaves out itself because of the limit on output.

#### Scenario: Connection ends early

- **WHEN** the connection to the cluster ends while a command runs or its output is on the way
- **THEN** the command is reported as failed for that reason, and no partial patch is stored

#### Scenario: Output read after the command ended

- **WHEN** a command ends while much of its output has not been received yet
- **THEN** all of it is received and the result is reported

#### Scenario: Background process

- **WHEN** a command ends and leaves a process behind that keeps its output open
- **THEN** the result is reported without waiting for that process

### Requirement: Ended sandboxes do not stay on the cluster

The system SHALL remove what belongs to a sandbox from the cluster, with its proxy and network rules, also if the execution process stopped before it could, and SHALL end every sandbox after its lifetime without the execution process.

#### Scenario: Execution process is gone

- **WHEN** the lifetime of a sandbox is over while the execution process is down
- **THEN** the sandbox stops running

#### Scenario: Leftovers

- **WHEN** the execution process starts and finds sandboxes that ended more than an hour ago
- **THEN** it removes them and what belongs to them, and leaves running ones alone

### Requirement: The execution process has few rights on the cluster

The account that the system uses on the cluster SHALL be able to manage only sandboxes and what belongs to them in one namespace, and beyond it only to read nodes, and that namespace SHALL refuse pods with privileges or access to the files of a node.

#### Scenario: Other namespace

- **WHEN** that account is used to read or create something in another namespace
- **THEN** the cluster refuses

#### Scenario: Privileged pod

- **WHEN** that account is used to create a privileged pod, or one that mounts a directory of the node
- **THEN** the cluster refuses

### Requirement: Both platforms behave the same

The system SHALL pass the same sandbox tests with local containers and on the cluster.

#### Scenario: Contract tests

- **WHEN** the sandbox tests run against either platform
- **THEN** all pass
