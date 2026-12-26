# Spec Delta

## MODIFIED Requirements

### Requirement: Invalid definitions are rejected

The system SHALL NOT start with an invalid definition, and SHALL name its folder and publish no definition. A definition is invalid if it has no prompt or no model, names a model without a price, has a setting the system does not support, names a tool that is neither built in nor configured for an external server, names an argument that a built-in tool does not have, or has a malformed role, version or limit.

#### Scenario: Unknown tool

- **WHEN** a definition lists a tool that does not exist
- **THEN** the system does not start, names the folder and the tool, and publishes no definition

#### Scenario: External tool that waits for approval

- **WHEN** a definition lists a configured external tool that nobody has approved
- **THEN** the system starts and publishes the version, and its runs do without the tool until it is approved

#### Scenario: Rule on an unknown argument

- **WHEN** a rule of a definition names an argument that its built-in tool does not have
- **THEN** the system does not start and names the folder, the tool and the argument

#### Scenario: No model

- **WHEN** a definition does not name a model
- **THEN** the system does not start and names the folder

#### Scenario: Model without a price

- **WHEN** a definition names a model that the price list does not have
- **THEN** the system does not start, names the folder and the model, and publishes no definition
