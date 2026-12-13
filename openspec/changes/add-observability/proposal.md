# Proposal

## Why

The five processes write separate logs and nothing else. There are no traces, metrics or health endpoints, although full traces are an exit criterion of phase 1.

## What Changes

- One trace per work item across all processes.
- Metrics for flow, quality and cost.
- Health endpoints.

## Capabilities

### New Capabilities

- `observability`: traces, metrics and health of the factory

### Modified Capabilities

None.

## Impact

- **Affected:** All runtimes; new `asf-platform-observability`.
- **Roadmap phase:** 1
- **Depends on:** nothing
