# Spec Delta

## Purpose

Extends what agents can do without bypassing the controls of the tool gateway.

## ADDED Requirements

### Requirement: External tools follow the same rules

The system SHALL apply allow-lists, limits, argument checks and audit to external tools.

#### Scenario: Tool not listed

- **WHEN** an external server offers a tool that is not on the role's list
- **THEN** the agent does not see it and cannot call it

### Requirement: Changed tools need approval

The system SHALL stop offering an external tool whose description or schema changed until a person approves it.

#### Scenario: Description changes

- **WHEN** a server changes the description of an approved tool
- **THEN** the tool is withheld and the change is reported

### Requirement: Credentials stay in the gateway

The system SHALL keep credentials of external servers out of prompts, workers and sandboxes.

#### Scenario: Call

- **WHEN** an agent calls an external tool
- **THEN** the gateway adds the credential and the agent never sees it
