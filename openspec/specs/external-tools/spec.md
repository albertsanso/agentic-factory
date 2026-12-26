# external-tools Specification

## Purpose

Extends what agents can do without bypassing the controls of the tool gateway.

## Requirements

### Requirement: External tools come from configured servers

The system SHALL offer tools only of the external MCP servers in its configuration, and of each server only the tools that the configuration names. It SHALL NOT start with an invalid configuration, and SHALL name what is wrong. Without configured servers it SHALL work as before.

#### Scenario: Tool that nobody configured

- **WHEN** a configured server offers a tool that the configuration does not name
- **THEN** it can be neither approved nor used

#### Scenario: Unknown repository

- **WHEN** the configuration of a server names a repository that the factory does not know
- **THEN** the system does not start, and names the server and the repository

#### Scenario: Credential over an open connection

- **WHEN** a server with a credential has an address that is neither https nor on the same machine
- **THEN** the system does not start, and names the server

#### Scenario: No servers

- **WHEN** no server is configured
- **THEN** agents have the tools of their version as before, and the tool gateway contacts no other system

### Requirement: External tools follow the same rules

The system SHALL apply allow-lists, limits, argument checks and audit to external tools, and SHALL mark their output as untrusted.

#### Scenario: Tool not listed

- **WHEN** an external server offers a tool that is not on the role's list
- **THEN** the agent does not see it and cannot call it

#### Scenario: Call is recorded

- **WHEN** an agent calls an external tool
- **THEN** the record names the server and the tool, and holds neither arguments nor result

#### Scenario: Instructions in a result

- **WHEN** an external tool returns text that tells the agent to ignore its task
- **THEN** the text reaches the model inside an untrusted marker that it cannot close

#### Scenario: Rule on an argument that the tool does not have

- **WHEN** a rule of an agent version names an argument that the approved schema of an external tool lacks
- **THEN** the tool is withheld from the runs of that version, and the reason names the rule

### Requirement: New tools need approval

The system SHALL offer an external tool only after a person with the approver role `security` approved the description and schema that the server gave, with a reason and the confirmation that the tool only reads. Agents SHALL get exactly the approved description and schema. The system SHALL record who approved what and when.

#### Scenario: Server configured for the first time

- **WHEN** a server is configured and its tools have been seen
- **THEN** they are listed with description and schema as waiting for approval, and no run gets them

#### Scenario: Changed while somebody was reading

- **WHEN** a person approves a definition that is no longer the one that the server gives
- **THEN** the approval is refused, and the present definition is named

#### Scenario: Operator without the role

- **WHEN** an operator who does not have the approver role `security` approves a tool
- **THEN** it is refused, and nothing changes

#### Scenario: Agent tries to approve

- **WHEN** a request to approve carries the identity of a run or a process of the factory
- **THEN** it is refused

### Requirement: Changed tools need approval

The system SHALL stop offering an external tool whose description or schema changed until a person approves it. It SHALL notice a change at most one minute after the server shows it, and before it makes a call with a definition that it checked longer ago than that.

#### Scenario: Description changes

- **WHEN** a server changes the description of an approved tool
- **THEN** the tool is withheld and the change is reported

#### Scenario: Reviewing the change

- **WHEN** a person looks at a withheld tool
- **THEN** they see the approved and the present definition

#### Scenario: Change is taken back

- **WHEN** the server gives the approved definition again
- **THEN** the tool is offered again without a new approval

#### Scenario: Run in progress

- **WHEN** a tool is withheld while an agent that was offered it is working
- **THEN** its next call returns an error that says so, nothing is sent to the server, and the run goes on

### Requirement: Only reading tools are offered

The system SHALL refuse to approve an external tool that the server describes as one that changes something.

#### Scenario: Tool that writes

- **WHEN** a person approves a tool that its server marks as not read-only
- **THEN** it is refused with that reason

#### Scenario: Server says nothing

- **WHEN** a server does not say whether a tool only reads
- **THEN** the list says so, and the tool can be approved only with the confirmation of the approver

### Requirement: Approvals can be withdrawn

The system SHALL let an operator or a person with the approver role `security` withdraw the approval of a tool with a reason. It SHALL take effect with the next request of every run, without a restart.

#### Scenario: Tool leaks

- **WHEN** a person withdraws a tool while agents use it
- **THEN** their next call returns an error, and nothing is sent to the server

#### Scenario: Back to an earlier definition

- **WHEN** a server gives a definition that was approved before the withdrawal
- **THEN** the tool stays withheld until somebody approves it again

### Requirement: Servers are limited to repositories

The system SHALL offer the tools of a server only to runs that work on a repository that the configuration of the server names.

#### Scenario: Other repository

- **WHEN** an agent version lists a tool of a server, and a run of it works on a repository that the server is not configured for
- **THEN** the run neither sees the tool nor can call it

#### Scenario: Evaluation

- **WHEN** a trial or a replay runs with such a version
- **THEN** the same rule applies to the repository that it works on

### Requirement: Credentials stay in the gateway

The system SHALL keep credentials of external servers out of prompts, workers and sandboxes.

#### Scenario: Call

- **WHEN** an agent calls an external tool
- **THEN** the gateway adds the credential and the agent never sees it

#### Scenario: Server repeats the credential

- **WHEN** the answer or error of a server contains the credential that it was sent
- **THEN** the agent, the logs and the records do not get it

#### Scenario: Redirect

- **WHEN** a server answers with a redirect to another address
- **THEN** it is not followed, and the call fails

### Requirement: Little leaves the factory

The system SHALL send an external server only the name and arguments of the call, and SHALL deny a call whose arguments are larger than a fixed limit.

#### Scenario: Source code as a query

- **WHEN** an agent passes the content of a large file to an external tool
- **THEN** the call is denied with a reason that names the limit, and nothing is sent

#### Scenario: Identity of the run

- **WHEN** a call reaches the server
- **THEN** it names neither the run, the work item, the repository nor a person, unless the agent wrote it into the arguments

### Requirement: An unavailable server does not stop work

The system SHALL answer a call to a server that fails, or does not answer in time, with an error that the agent can read. The factory and runs that do not need the server SHALL go on.

#### Scenario: Server is down

- **WHEN** an agent calls a tool of a server that cannot be reached
- **THEN** it gets an error that names the server, and the run keeps its attempt

#### Scenario: Server is down at the start

- **WHEN** the tool gateway starts while an external server cannot be reached
- **THEN** it becomes ready, and the list of tools shows the server with the reason

#### Scenario: Very long result

- **WHEN** a tool returns more text than the limit for results
- **THEN** the agent gets the beginning and the end, and a note that says how much was left out
