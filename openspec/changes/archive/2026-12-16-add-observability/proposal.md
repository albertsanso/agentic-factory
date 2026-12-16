# Proposal

## Why

The five processes write separate logs and nothing else. There are no traces, metrics or health endpoints, although full traces are an exit criterion of phase 1.

## What Changes

- One trace per run, with all its attempts, across all processes. Each span names its work item, so the runs of a work item can be found together.
- Metrics for flow, quality and cost, pushed over OTLP: lead time, rework rounds, the share of cancelled work items and of failed runs, cost, and time waiting at gates.
- Liveness and readiness of each process, on a separate management port without authentication.
- No prompts, file content or tokens in telemetry. Without a configured collector nothing is exported.

Not included:

- One trace across the whole life of a work item. It would stay open for days, through gates and reviews; waiting is measured as metrics instead. The design says why.
- Figures per work item or per period for people. That is `add-factory-dashboard`.
- The content of a run: prompts, answers, files. That is `trace-agent-runs`.
- Dashboards and alerts in a monitoring tool. The operator's tools stay the system of record.

## Capabilities

### New Capabilities

- `observability`: traces, metrics and health of the factory

### Modified Capabilities

None.

## Impact

- **Affected:** All runtimes; new module `asf-platform-observability`; `asf-platform-messaging` (telemetry from appended events); new events in `asf-work-management` and `asf-governance`; the agent worker gets a small web server for its health.
- **New ports:** one management port per process.
- **Roadmap phase:** 1
- **Depends on:** nothing
