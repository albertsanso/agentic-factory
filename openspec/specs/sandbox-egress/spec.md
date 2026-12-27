# sandbox-egress Specification

## Purpose

Lets builds fetch dependencies without giving generated code a way to send data out.

## Requirements

### Requirement: Egress is denied by default

The system SHALL block all network traffic of a sandbox unless its repository allows the destination.

#### Scenario: No allow-list

- **WHEN** code in the sandbox of a repository without an allow-list opens a connection
- **THEN** the connection fails

#### Scenario: Internal service

- **WHEN** code in a sandbox tries to reach another process of the factory
- **THEN** the connection fails, whatever the allow-list says

#### Scenario: Host of the sandbox

- **WHEN** code in a sandbox with an allow-list connects to a service of its host or node through an address on the network of the sandbox, IPv4 or IPv6
- **THEN** the connection fails

### Requirement: Allowed destinations are named

The system SHALL allow traffic only to the hosts listed for the repository.

#### Scenario: Allowed registry

- **WHEN** a build downloads a package from a listed registry
- **THEN** the download succeeds

#### Scenario: Other host

- **WHEN** the same build contacts a host that is not listed
- **THEN** the request is refused

### Requirement: Egress is recorded

The system SHALL record the run, host and decision of every request that leaves a sandbox.

#### Scenario: Refused request

- **WHEN** a request is refused
- **THEN** a record with the run and the host exists
