# Spec Delta

## Purpose

Decides how much scrutiny a change needs, independently of what the agents claim.

## ADDED Requirements

### Requirement: Changes get a risk tier

The system SHALL compute a tier from 0 to 3 from the collected changes by rules that are part of the configuration.

#### Scenario: Protected files

- **WHEN** a change touches CI, policy or infrastructure files
- **THEN** its tier is 3

#### Scenario: Documentation only

- **WHEN** a change touches only documentation
- **THEN** its tier is 0

### Requirement: Agents cannot lower the tier

The system SHALL let agents raise the tier of a change but never lower it.

#### Scenario: Agent claims low risk

- **WHEN** an agent rates a tier 3 change as tier 1
- **THEN** the tier stays 3
