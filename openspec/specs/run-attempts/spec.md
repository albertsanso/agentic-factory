# run-attempts Specification

## Purpose

Guarantees that a run fails for lack of attempts only when agents had the chance to work on it.

## Requirements

### Requirement: Unreachable tools do not use up runs

The system SHALL NOT use up an attempt of a run because the agent worker could not reach the tool gateway before the agent started, as long as the worker keeps its claim.

#### Scenario: Tool gateway is down while runs wait

- **WHEN** the tool gateway is unreachable for a minute while more runs wait than workers can perform at once
- **THEN** every run is performed after the tool gateway is back, in the attempt that was waiting or in its first one
