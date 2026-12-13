# Spec Delta

## Purpose

Guarantees that a run fails for lack of attempts only when agents had the chance to work on it.

## ADDED Requirements

### Requirement: Unreachable tools do not use up runs

The system SHALL NOT fail a run for lack of attempts because the agent worker could not reach the tools before the agent started.

#### Scenario: Tool gateway is down while runs wait

- **WHEN** the tool gateway is unreachable for a minute while more runs wait than workers can perform at once
- **THEN** no run fails, and all of them are performed after the tool gateway is back
