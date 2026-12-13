# Spec Delta

## Purpose

Shows operators what the factory is doing, what it costs and where it is stuck.

## ADDED Requirements

### Requirement: Work items are traceable

The system SHALL produce one trace per work item, with spans for runs, model calls, tool calls and gates.

#### Scenario: Slow work item

- **WHEN** an operator opens the trace of a work item
- **THEN** the time spent in each run, model call and tool call is visible

### Requirement: Content stays out of telemetry

The system SHALL NOT put prompts, file content or tokens into traces and metrics by default.

#### Scenario: Default configuration

- **WHEN** a run reads a file
- **THEN** the telemetry contains the tool name and size, but not the content

### Requirement: Factory metrics are published

The system SHALL publish lead time, rework rounds, failure rate and cost per work item.

#### Scenario: Finished work item

- **WHEN** a work item is done
- **THEN** the metrics include it

### Requirement: Processes report their health

Each process SHALL report whether it is alive and ready to work.

#### Scenario: Database down

- **WHEN** the control plane cannot reach its database
- **THEN** it reports that it is not ready
