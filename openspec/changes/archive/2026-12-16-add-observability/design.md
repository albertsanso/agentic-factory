# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- No process has Actuator, Micrometer, OpenTelemetry or a logging context today. Calls between processes go through Spring's `RestClient` and are served by Spring MVC. Spring Boot 4 can observe both, but the clients here are built with the static `RestClient.builder()`, so each is given the observation registry, and the MCP client is given the propagators.
- A run crosses asynchronous boundaries: the outbox, DBOS workflows, the run queue that workers poll, and the collection of the diff after the result. A worker learns which run it has only from the answer to `POST /runs/claim`, so it cannot start a trace before the claim and pass it along.
- A work item lives for hours or days: gates wait for people, pull requests wait for review and come back as rework. Trace backends expect traces of seconds or minutes, and search within limited time windows.
- Delivery of events is at least once. Anything that counts delivered events counts some of them twice.
- `-core` and `-api` modules may not use frameworks (Maven Enforcer). Metrics cannot be recorded in command handlers directly.
- There is no event for a work item that is done or blocked, and `GateDecided` does not say when its gate opened.
- Every receiving runtime denies by default, and a test compares its access rules with its mappings. The tool gateway checks only the run token. The agent worker has no web server.
- The worker handles untrusted content and is not trusted for figures (see `meter-model-usage`).

## Goals / Non-Goals

**Goals:**

- An operator finds where a slow run spent its time, across all processes and attempts, by searching for a work item.
- Metrics are counted once per change of state, whatever the delivery does.
- Without a collector, the processes behave and perform as they do now.

**Non-Goals:**

- One trace for the whole life of a work item.
- Logs shipped to a collector. Logs stay where they are; they only gain the trace and span ID.
- Telemetry from inside sandboxes. They have no network.
- Tracing the internals of DBOS.

## Decisions

### One trace per run, with a derived trace ID

The trace ID of a run is the 128 bits of its `RunId`, which is a random UUID. Every process that works on the run opens its spans in that trace, without receiving context from anyone: the control plane when it hands out the run and when it collects the diff, the worker after the claim, and through normal W3C propagation over HTTP, the gateways and the execution process.

Two span IDs are derived as well, from a hash of the run ID and of the run ID with the attempt number:

```
 trace = RunId
 +-- run          span ID = h(run)            written by the control plane when the run ends
     +-- attempt  span ID = h(run, attempt)   written by the control plane when the attempt ends
         +-- claim                            control plane --> execution (removes the last sandbox)
         +-- agent loop                       worker
         |   +-- model call                   worker --> llm-gateway
         |   +-- tool call                    worker --> tool-gateway --> execution (the first one creates the sandbox)
         +-- report result, collect diff      control plane --> execution
```

Because they are derived, every process can name the parent of its spans before that parent is written. The control plane writes the run and attempt spans once they end, with their real start times (queued, claimed) and end times (final status, result or lost lease). It builds them as finished span data and hands them to the exporter, since the SDK does not let a live span choose its own ID. While a run is going on, a backend shows its trace without a root; once the run ends, it is complete.

The control plane writes the run and attempt spans, not the worker: the control plane holds the times, survives a dead worker, and is trusted. It stored when a run was queued, but not when an attempt was claimed, so `agent_execution.run` gains a nullable `claimed_at`.

`asf-platform-observability` holds the derivation, the span names and the attribute keys (`asf.work_item.id`, `asf.run.id`, `asf.run.attempt`, `asf.stage`, `asf.agent.role`), so the five runtimes use one vocabulary. Model call spans follow the OpenTelemetry GenAI conventions for model, token counts and cost, without the attributes for prompts and completions.

Work outside runs (workflow transitions, delivery, polling pull requests) gets short traces of its own from the default observations, with `asf.work_item.id` where the code knows it.

Alternatives:

- **One trace per work item, ID derived from the work item.** One trace to open, but it stays open for days, the root span is written last, and backends limit duration and span count. Waiting is better measured as metrics.
- **Carry `traceparent` with the claim answer and store it with the run and the outbox row.** Standard, but it changes the claim contract and two tables, and every new path must copy it. A derived ID needs neither and survives repeated deliveries.
- **A trace per attempt.** Fits "each attempt has its own token and sandbox", but a lost lease and its retry would be in different traces, and that is where slow runs hide.

### Metrics come from events when they are appended

`Outbox.append` notifies listeners after the transaction commits. A listener in `asf-platform-observability` maps events to metrics. An event is appended once, when the state changes; a repeated command changes nothing and appends nothing. So metrics count each change once, however often the event is delivered, and the `-core` modules stay free of Micrometer.

The work item aggregate records three new events: `WorkItemDone`, `WorkItemBlocked` and `ReworkRoundStarted`. `WorkItemDone` and `WorkItemCancelled` carry what the metrics need: repository, workflow and version, and the time the intent arrived, which the `Intent` holds. `ReworkRoundStarted` names the cause of a round (defects, requested changes, review, checks or conflict) when the work item takes on the new run, as `rework` and `revise` already decide. The aggregate keeps one counter of rounds that a review resets, and does not know the causes of earlier rounds, so rounds are counted as they start, not summed when the work item ends; the average per work item is their count over the finished ones. `GateDecided` gains the time its gate opened. `RunCompleted`, `RunFailed` and `DefectsFound` gain the agent role and the number of attempts, which the run metrics are labelled with. A block carries where it happened (`stage`, `delivery` or `checks`) and not its reason, which is free text, partly written by agents, and may neither leave as content nor become a label. Cost is not known in work management; for a finished work item the listener asks `asf-agent-execution` for it through its `api`, after the commit.

Nothing subscribes to the new events yet, which `meter-model-usage` showed is fine.

| Metric | Type | From | Labels |
|---|---|---|---|
| `asf.work_item.lead_time` | histogram | `WorkItemDone`, `WorkItemCancelled` | repository, workflow, outcome |
| `asf.work_item.rework_rounds` | counter | `ReworkRoundStarted` | repository, workflow, cause |
| `asf.work_item.cost` | histogram (USD) | same | repository, workflow, outcome |
| `asf.work_item.finished` | counter | same | repository, workflow, outcome |
| `asf.work_item.blocked` | counter | `WorkItemBlocked` | repository, reason |
| `asf.run.finished` | counter | `RunCompleted`, `DefectsFound`, `RunFailed` | role, status |
| `asf.run.attempts` | histogram | same | role |
| `asf.model.cost` | counter (USD) | `ModelUsageRecorded` | role, model |
| `asf.gate.wait` | histogram | `GateDecided` | stage, decision |
| `asf.work_item.in_status` | gauge | a query, when exported | status |

The two failure rates are `asf.work_item.finished{outcome=cancelled}` over all finished work items, and `asf.run.finished{status=failed}` over all finished runs. Monitoring tools compute them; the factory publishes the counters. BLOCKED is not counted as a failure: it is not final, and people often unblock it.

Lead time runs from the intent to DONE: the merge for repositories on GitHub, at once for the others.

No label is a work item or run ID: each would make a series of its own. Figures per work item stay with `model-usage-metering` and `add-factory-dashboard`.

Alternatives:

- **A subscription to the outbox.** Counts redelivered events twice, and late.
- **Record in command handlers.** Exactly when the state changes, but `-core` may not use Micrometer, and a port for it in every context is more code than one listener.

### Health on a separate management port

Each process serves Actuator's liveness and readiness on its own management port, the API port plus 1000 by default and configurable. No authentication, and only the status, never the components. Nothing else is exposed there.

| Process | Ready when |
|---|---|
| control plane | the database answers and DBOS has started |
| LLM gateway | its credentials are loaded and the control plane answers |
| tool gateway | the control plane and the execution process answer |
| execution | the container tool answers |
| agent worker | the control plane answers |

The API ports stay under `TokenSecurity` as they are, so the deny-by-default rule and the tests that compare rules with mappings do not change. The agent worker gets Spring MVC for this port alone; it serves nothing else.

Alternatives:

- **An anonymous rule for health on the API port.** One port less, but the first exception to "every call is authenticated", and the tool gateway has no rules to add it to.
- **No endpoint, health as a metric.** Nothing a container platform can probe.

### Export over OTLP, off by default

Traces and metrics go over OTLP to a collector that the operator runs, through Spring Boot's OpenTelemetry support. Both exporters are off unless an endpoint is configured (one environment variable, named in the README), so a local run and the existing tests change nothing. There is no Prometheus endpoint: pushing leaves health as the only thing without authentication.

Logs get the trace and span ID in each line, so a log line leads to its trace.

Alternative: **a Prometheus scrape endpoint.** Common, but it needs either authentication that scrapers do not have or an open port that shows the factory's figures.

### Content is kept out by construction, and tested

Spans carry names, IDs, sizes, durations, token counts and statuses. The default HTTP observations record the URI template, method and status, never bodies or query strings. Tool call spans carry the tool name and the sizes of arguments and result. Model call spans carry the model and usage. No setting turns content on; `trace-agent-runs` is where content goes.

The end-to-end test that checks traces also checks that no exported attribute contains the prompt, the file content or the token of its run.

### Tests

- Unit tests of the derivation and of the mapping from events to metrics, in `asf-platform-observability`.
- In `asf-e2e-tests`, a test that runs the five processes against a small OTLP receiver started by the test: the spans of a run from all processes share one trace ID, both attempts of a retried run are in it, the run and attempt spans are complete once the run ends, and no content leaked. It also checks that each management port answers without a token and each API port refuses health without one.

## Risks / Trade-offs

- [Until a run ends, its trace has no root, and a backend may show it as incomplete] → The run and attempt spans are written as soon as they end. A run that never ends is visible as such in the run records.
- [If the control plane dies between the end of an attempt and writing its span, the span is lost] → The child spans still share the trace ID and stay findable. Telemetry is not the record; the run tables are.
- [The run ID is also the trace ID, so anyone who can read traces can read run IDs] → IDs are not secrets here; tokens and content are what the spec keeps out.
- [Hand-built span data depends on SDK types that may change between versions] → It is confined to one class in `asf-platform-observability`, with a unit test against the exporter.
- [A new attribute added later may leak content] → The end-to-end test checks all exported attributes, not a list of known ones.
- [The listener's query for cost adds work after each finished work item] → One query per finished work item, after the commit, outside the request.

## Migration Plan

One migration adds the nullable column `claimed_at` to `agent_execution.run`; an attempt claimed before it has no span. Nothing else to migrate, and the new events start with the release that adds them. Work items that finished before it are simply not in the metrics. Health and telemetry need no order of deployment. To roll back, deploy the previous release; events that it does not know are delivered to no subscription.
