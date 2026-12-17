# Spec Delta

## Purpose

Keeps agents working when one host of their model is unavailable, and sends a repository's traffic only to hosts that its data policy allows.

## ADDED Requirements

### Requirement: Agents name models, not hosts

The system SHALL serve the model of a run's agent version from any host that serves that model, and an agent version SHALL NOT name a host. Each host SHALL be given the model under the name that host uses for it.

#### Scenario: Same agent on two hosts

- **WHEN** one call of a run is served by the Anthropic API and the next by a cloud host
- **THEN** both calls go to the model of the run's agent version, with its effort

#### Scenario: Model not served by a host

- **WHEN** an allowed host does not serve the model of the run's agent version
- **THEN** the system skips that host for the run

### Requirement: Calls fail over between hosts

The system SHALL send a call to the next allowed host, in the repository's order, when a host fails it with an error that a later attempt might not get, and SHALL return an error to the agent only when no allowed host answered. It SHALL NOT fail over on an error that the request itself causes.

#### Scenario: Host is down

- **WHEN** the first allowed host fails a call because it is unavailable
- **THEN** the next allowed host answers it, and the agent gets that answer without noticing the switch

#### Scenario: Conversation continues on another host

- **WHEN** earlier calls of an attempt were answered by one host and the next call is answered by another
- **THEN** the attempt keeps its conversation and its sandbox, and goes on

#### Scenario: Invalid request

- **WHEN** a host rejects a call because the request is invalid
- **THEN** no other host gets the call, and the agent gets the error

#### Scenario: All hosts fail

- **WHEN** every allowed host fails a call with an error that a later attempt might not get
- **THEN** the agent gets an error that says it may try again

#### Scenario: Answer breaks off

- **WHEN** a host fails after it started to answer
- **THEN** the next allowed host gets the whole call again

### Requirement: Hosts follow the repository's data policy

The system SHALL send a run's calls only to the hosts that the run's repository allows, and SHALL try them in the order the repository lists them. A repository that lists no hosts SHALL use the Anthropic API only.

#### Scenario: Host not allowed

- **WHEN** the allowed hosts of a repository have failed a call and another host is configured but not allowed for it
- **THEN** nothing is sent to that host, and the agent gets an error

#### Scenario: Repository lists no hosts

- **WHEN** a repository does not list hosts
- **THEN** its runs use the Anthropic API only, as before

#### Scenario: Policy names a host the gateway cannot reach

- **WHEN** a repository lists a host for which the system has no configuration
- **THEN** the system does not start, and names the repository and the host
