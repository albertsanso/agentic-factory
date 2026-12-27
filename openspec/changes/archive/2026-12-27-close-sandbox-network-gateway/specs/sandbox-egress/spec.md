# Spec Delta

## MODIFIED Requirements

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
