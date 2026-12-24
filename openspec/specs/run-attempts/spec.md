# run-attempts Specification

## Purpose

Guarantees that a run fails for lack of attempts only when agents had the chance to work on it.

## Requirements

### Requirement: Unreachable tools do not use up runs

The system SHALL NOT use up an attempt of a run because the agent worker could not reach the tool gateway before the agent started, as long as the worker keeps its claim. The same SHALL hold, for outages of up to five minutes, for the execution service and whatever else the context pack of the run needs.

#### Scenario: Tool gateway is down while runs wait

- **WHEN** the tool gateway is unreachable for a minute while more runs wait than workers can perform at once
- **THEN** every run is performed after the tool gateway is back, in the attempt that was waiting or in its first one

#### Scenario: Execution service restarts while runs wait

- **WHEN** the execution service is unreachable for less than five minutes while more runs wait than workers can perform at once
- **THEN** no run loses an attempt because its context pack could not be read

#### Scenario: Sandbox that can never be created

- **WHEN** the sandbox of a run cannot be created for longer than five minutes
- **THEN** the attempt ends, and the work item is blocked once the attempts of the run are used up
