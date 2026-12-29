# Spec Delta

## ADDED Requirements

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
