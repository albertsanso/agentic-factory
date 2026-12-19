# observability Specification

## Purpose

Shows operators what the factory is doing, what it costs and where it is stuck.

## Requirements

### Requirement: Runs are traceable

The system SHALL produce one trace per run, with a span for each attempt and spans for the model calls, tool calls and sandbox commands of that attempt, from every process that takes part. Each span SHALL name its work item, run, stage and agent role.

#### Scenario: Slow work item

- **WHEN** an operator searches traces by the ID of a work item
- **THEN** they find one trace per run of that work item, and the time spent in each attempt, model call and tool call is visible

#### Scenario: Lost lease

- **WHEN** a worker loses the lease of a run and another worker retries it
- **THEN** both attempts appear in the same trace

### Requirement: Content stays out of telemetry

The system SHALL NOT put prompts, model answers, file content, command output or tokens into traces and metrics.

#### Scenario: Default configuration

- **WHEN** a run reads a file
- **THEN** the telemetry contains the tool name and size, but not the content

### Requirement: Factory metrics are published

The system SHALL publish lead time, rework rounds and cost of finished work items, the share of work items that ended cancelled, the share of runs that failed after their last attempt, and the time that gates waited for a decision. No metric SHALL be broken down by individual work item or run.

#### Scenario: Finished work item

- **WHEN** a work item is done or cancelled
- **THEN** the metrics include it once, even if its events are delivered more than once

#### Scenario: Decided gate

- **WHEN** a person decides a gate
- **THEN** the time from its opening to the decision is in the metrics

### Requirement: Telemetry export is optional

The system SHALL export traces and metrics only to a collector that the operator configures, and SHALL work unchanged without one.

#### Scenario: No collector

- **WHEN** no collector is configured
- **THEN** the processes export nothing and deliver work as before

### Requirement: Processes report their health

Each process SHALL report whether it is alive and whether it is ready to work, on a port separate from its API, without authentication and without details of its components.

#### Scenario: Database down

- **WHEN** the control plane cannot reach its database
- **THEN** it reports that it is not ready

#### Scenario: Health is not the API

- **WHEN** a caller without a token asks the API port of a process for its health
- **THEN** the request is refused like any other unauthenticated call
