# sandbox-isolation Specification

## Purpose

Contains generated code even when it exploits a vulnerability in the operating system.

## Requirements

### Requirement: Sandboxes do not share the host kernel

The system SHALL run the code of every sandbox, whether for work or for a scan, on a kernel other than that of the host, unless the operator chose to share it.

#### Scenario: Kernel visible to the code

- **WHEN** code in a sandbox reads the kernel version
- **THEN** it does not see the kernel of the host

#### Scenario: Scan

- **WHEN** the factory scans a change
- **THEN** the scanners run behind the same boundary

### Requirement: Isolation is checked and not assumed

The system SHALL check in each new sandbox that its kernel is not that of the host before anything of the repository enters it, and SHALL remove a sandbox that fails the check or cannot be checked.

#### Scenario: Runtime is missing

- **WHEN** the host does not have the runtime that provides the isolation
- **THEN** no sandbox starts, and the error names the missing isolation

#### Scenario: Container tool ignores the runtime

- **WHEN** the container tool accepts the request for the runtime and starts an ordinary container
- **THEN** the sandbox is removed before the repository is copied into it, and the error says that it has the kernel of the host

#### Scenario: Kernel cannot be read

- **WHEN** the kernel of the sandbox or that of the host cannot be read
- **THEN** the sandbox is removed, as if it had failed the check

#### Scenario: Run without isolation

- **WHEN** no sandbox with the required isolation can start for a run
- **THEN** the run does not succeed, and no weaker sandbox takes its place

### Requirement: Sharing the kernel is an explicit choice

The system SHALL start sandboxes that share the kernel of the host only if a setting of the execution process says so, and SHALL warn about it whenever that process starts.

#### Scenario: Nothing is set

- **WHEN** the execution process starts without that setting
- **THEN** its sandboxes need the isolation

#### Scenario: Development machine

- **WHEN** an operator sets that sandboxes share the kernel
- **THEN** sandboxes start as ordinary containers, and the log of the execution process warns about it

### Requirement: Isolation keeps the other limits

The system SHALL keep the limits of a sandbox on network, privileges, memory, processes, disk space and lifetime when it has a kernel of its own.

#### Scenario: Too much memory

- **WHEN** code in an isolated sandbox uses more memory than its limit
- **THEN** at most that sandbox ends, and other work goes on

#### Scenario: Too many processes

- **WHEN** code in an isolated sandbox starts processes without end
- **THEN** at most that sandbox ends, and other work goes on

#### Scenario: Allowed hosts

- **WHEN** a repository lists hosts that its sandboxes may reach
- **THEN** an isolated sandbox reaches those and no others, and each request is recorded
