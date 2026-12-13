# Spec Delta

## Purpose

Matches cost and capability to each task and avoids dependence on one provider.

## ADDED Requirements

### Requirement: Models are chosen per agent

The system SHALL use the model and effort of the agent definition for each request.

#### Scenario: Two roles

- **WHEN** two roles are configured with different models
- **THEN** each role's requests go to its own model

### Requirement: Conversations stay with one provider

The system SHALL NOT move a conversation to another provider after its first answer.

#### Scenario: Outage in the middle of a run

- **WHEN** the provider fails during a run and the retries are used up
- **THEN** the run starts a new attempt, which may use the next provider

### Requirement: Failover follows policy

The system SHALL use only the providers that the repository's data policy allows.

#### Scenario: Provider not allowed

- **WHEN** the next provider is not allowed for the repository
- **THEN** the run waits or fails, and nothing is sent to that provider
