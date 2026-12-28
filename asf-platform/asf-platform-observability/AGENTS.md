# asf-platform-observability

Traces, metrics and health, in the vocabulary that all processes share.

## Contents

- `RunTrace`: the trace and span IDs of a run and its attempts, derived from the run ID
- `Telemetry`: the names of spans and attributes
- `Spans`, `OpenSpan`, `RunIdentity`: open a span, also in the trace of a run that is only known by its ID
- `FinishedSpans`: writes the run and attempt spans after they ended; the only class that builds span data of the SDK
- `ObservabilityDefaults`: the shared settings; export only with `ASF_OTLP_ENDPOINT`
- `ObservabilityAutoConfiguration`: the beans above, the tagging of spans from the baggage, and no traces for health probes and claim polling
- `WithoutMessages`: strips messages and stack traces of failures from every exported span
- `HealthEndpointsOnly`, `ManagementPortConfiguration`, `ManagementPortSecurityAutoConfiguration`: what a management port serves, without a token
- `Answers`: whether another process answers, for readiness
- `PlatformRequestThreadsAutoConfiguration`: Tomcat serves requests on platform threads, also with `spring.threads.virtual.enabled`
- `FactoryMetrics`: an `OutboxListener` that maps events to the metrics of the factory; only the control plane registers it; also the counters of chat messages and the gauge of the chat connection, which the control plane calls directly

## Rules

- OTLP is sent with the JDK's HTTP client. The default OkHttp sender stays excluded: the Claude SDK of the LLM gateway needs another major version of OkHttp.
- Spans carry names, IDs, sizes, durations, token counts and statuses. Never content: no prompts, answers, arguments, output or tokens, and no setting that turns content on.
- Changing how `RunTrace` derives an ID splits the traces of running runs between releases.
- `spring-boot-starter-webmvc` and `spring-boot-starter-security` are optional, so that the module adds no web server or security to a process.
- Metrics are counted from appended events, so once per change. No label names a work item or run, and no label takes free text.
- `asf-platform-messaging` and the `api` modules of work management, governance and agent execution are optional dependencies, for `FactoryMetrics` only.
- Requests run on platform threads; scheduled and asynchronous tasks stay on virtual threads. A virtual thread that blocks while the JVM loads a class for it stays pinned to its carrier, and the first burst of requests once pinned every carrier and froze the control plane at startup.
- Each process that has this module must say its management port and what its readiness includes in its own `application.yaml`, and bind it to the same address as its API.

## Dependencies

- Uses: `asf-platform-kernel`; optionally `asf-platform-messaging`, `asf-work-management-api`, `asf-governance-api`, `asf-agent-execution-api`
- Used by: the runtimes

## Tests

`./mvnw verify -pl asf-platform/asf-platform-observability -am` (`RunTraceTest`, `SpansTest`, `FinishedSpansTest`, `WithoutMessagesTest`; `ExportTest`: what is sent with and without a collector; `ManagementPortTest`; `FactoryMetricsTest`; `PlatformRequestThreadsTest`).
