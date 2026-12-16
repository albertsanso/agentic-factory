# Tasks

Before changing a module, read the `java-ddd-toolkit` skill and the module's `AGENTS.md`. Each task updates the `AGENTS.md` of the modules it changes. It also updates the README where it changes what people configure or call.

The default, with no collector configured, must leave every existing test unchanged. `SmokeIT` is not part of this change.

## 1. The observability module

- [x] 1.1 Create `asf-platform-observability` with Spring Boot's OpenTelemetry support, and add it to `asf-platform/pom.xml` and to the table in `asf-platform/AGENTS.md`. Remove it from "Planned but not present yet", and add observability to the line of `asf-platform` in the root `AGENTS.md`. Verify that `./mvnw verify -pl asf-platform/asf-platform-observability -am` builds and the Enforcer rule passes.
- [x] 1.2 Add `RunTrace`: the trace ID taken from the 128 bits of a `RunId`, and the span IDs of a run and of an attempt derived from a hash of the run ID and attempt number, never zero. Add the attribute keys (`asf.work_item.id`, `asf.run.id`, `asf.run.attempt`, `asf.stage`, `asf.agent.role`) and span names as constants. Verify in `RunTraceTest`: the IDs are valid W3C IDs, the same run gives the same IDs in any process, and different attempts give different span IDs.
- [x] 1.3 Add a way to run code in the span of a run or attempt whose parent is the derived span, without a live parent, so that every process can open spans in the trace of a run it only knows by ID. Verify with an in-memory exporter in a unit test: two spans opened in different threads for the same run share the trace ID and name the derived parent.
- [x] 1.4 Add `FinishedSpans`, which builds the finished run and attempt spans, with their derived IDs, given start and end times and attributes, and hands them to the configured exporter. Keep the SDK types inside this one class. Verify with an in-memory exporter that the spans have the derived IDs, the given times and the attributes, and that the attempt names the run span as its parent.
- [x] 1.5 Make export off unless `ASF_OTLP_ENDPOINT` is set, for traces and metrics alike, and put the trace and span ID in the logging pattern. Verify in a Spring test of the module: without the variable no exporter is created and no connection is attempted; with it, both exporters point to it. Document `ASF_OTLP_ENDPOINT` in the README, in a new section on observability.

## 2. Health on a management port

- [x] 2.1 Add Actuator to the observability module with a shared configuration: the management port from `ASF_MANAGEMENT_PORT`, only the `liveness` and `readiness` groups exposed, no component details, nothing else on that port, and no `TokenSecurity` on it. Verify in a Spring test of the module that `/actuator/health/liveness` and `/actuator/health/readiness` answer on the management port without a token, other Actuator endpoints are not found there, and the main port still refuses health without a token.
- [x] 2.2 Wire it into the control plane (default `9080`), with readiness on the database and on DBOS having started. Verify in a control plane test: readiness is down while the database is unreachable and up once it answers; the test that compares access rules with mappings passes unchanged.
- [x] 2.3 Wire it into the LLM gateway (`9081`), with readiness on loaded credentials and a reachable control plane; the tool gateway (`9082`), with readiness on a reachable control plane and execution process; and the execution process (`9083`), with readiness on the container tool. Verify in each runtime's test that readiness goes down when its dependency is missing.
- [x] 2.4 Give the agent worker Spring MVC serving only the management port (`9084`), with readiness on a reachable control plane. Verify in a worker runtime test that the port answers liveness and readiness, that readiness is down without a control plane, and that no other endpoint is served.
- [x] 2.5 Document the management ports, their defaults and what "ready" means for each process in the README. Verify that the documented `curl` commands answer when the processes run as the README starts them.

## 3. Run traces

- [x] 3.1 In the control plane, open the claim and sandbox creation in the attempt span of the claimed run, so that the call to the execution process carries the run's trace. Do the same for reporting the result and collecting the diff. Verify in an `asf-agent-execution` or control plane test with an in-memory exporter that these spans carry the run's trace ID and the attempt span as their parent.
- [x] 3.2 Write the run span when a run reaches a final status, and the attempt span when an attempt ends with a result or a lost lease, through `FinishedSpans`, with start times from queueing and claiming. Write each once, also when the event that ends it is handled twice. Verify with an in-memory exporter: a succeeded run, a run with defects, a failed run after three lost leases and a cancelled run each give one run span and one span per attempt, with the right times and status.
- [x] 3.3 In the worker, open the agent loop of a claimed run in its attempt span, with one span per model call and per tool call, carrying model and usage, or tool name and the sizes of arguments and result. Make `HttpLlmClient` and `McpToolbox` propagate W3C trace context. Verify in `asf-agent-worker-core` and adapter tests with an in-memory exporter that the spans have the run's trace ID and no prompt, answer or argument text.
- [x] 3.4 In the LLM gateway, the tool gateway and the execution process, join the incoming trace context and add spans for the call to Claude (model, token counts, cost, following the GenAI conventions without prompt or completion attributes), the tool call (tool name, sizes) and the sandbox command (exit code, duration, output size). Verify in each module's tests with an in-memory exporter that the spans continue the incoming trace and carry none of the content.
- [x] 3.5 Tag the short traces of workflow transitions, delivery and pull request polling with `asf.work_item.id` where the code knows it. Verify in an orchestrator or change delivery test with an in-memory exporter that the attribute is present.

## 4. Metrics from appended events

- [x] 4.1 Let `Outbox.append` notify `OutboxListener`s after the transaction commits, and not at all when it rolls back. Verify in `asf-platform-messaging` tests: a committed append notifies once, a rolled-back one never, and a listener that throws does not affect the commit or the other listeners.
- [x] 4.2 Add to `WorkItem` the events `WorkItemDone`, `WorkItemBlocked` and `ReworkRoundStarted`, and extend `WorkItemCancelled`, with the fields in the design: repository, workflow and version, the time the intent arrived, the reason of a block, and the cause of a round. Record them only when the state changes: on `complete` and `merged`, on `block` and `blockInReview`, and in `rework`, `requestChanges` and `revise` when the work item takes on the new run. Translate them in `asf-work-management-persistence`. Verify in `WorkItemTest` that each is recorded once, and not when the command is repeated or refused.
- [x] 4.3 Add the time the gate opened to `GateDecided`. Verify in a governance persistence test that it is the gate's `openedAt`.
- [x] 4.4 Make the changed events readable both ways between releases: older events without the new fields are read with them empty, and events with the new fields are read by the records of the release before. Verify in `OlderReleasesTest` for `WorkItemCancelled` and `GateDecided`.
- [x] 4.5 Add the listener in `asf-platform-observability` that maps events to the metrics of the design's table, without work item or run IDs as labels. For a finished work item, look up its cost through the `api` of agent execution, after the commit. Add the gauge of work items per status, read when exported. Verify in unit tests with an in-memory meter registry: each event updates its metric once with the right labels, `asf.run.finished` and `asf.work_item.finished` carry the statuses the two failure rates need, and a failing cost lookup records the other metrics.
- [x] 4.6 Register the listener in the control plane. Verify in a control plane test that a work item that goes to DONE through the API is counted once in `asf.work_item.finished`, also after its events are replayed. Document the metrics, their labels and the two failure rates in the README's observability section.

## 5. End to end

- [x] 5.1 Add to `asf-e2e-tests` a small OTLP receiver over HTTP, and let `Factory` set `ASF_OTLP_ENDPOINT` and the management ports for the five processes when a test asks for it. Add `ObservabilityIT`, in which a work item with a retried run is delivered. Verify that:
  - the spans of each run from all processes share one trace ID, and both attempts are in it;
  - the run and attempt spans arrive once the run ends;
  - a search by `asf.work_item.id` finds every run of the work item;
  - no exported attribute contains the prompt, the content of a file the agent read, or a run token;
  - the finished work item is counted once in the metrics;
  - each management port answers without a token, and each API port refuses health without one.
- [x] 5.2 Run `./mvnw verify` with no collector configured and verify that all existing tests pass unchanged.

## Workflow follow-up

- Sync the `observability` spec and archive the change once the owner has reviewed it.
