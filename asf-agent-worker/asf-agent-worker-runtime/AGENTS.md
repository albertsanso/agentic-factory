# asf-agent-worker-runtime

Spring Boot process. Its web server answers health only.

## Contents

- `AgentWorkerApplication`: wiring
- `WorkerPool`: parallel workers; pushes `WorkOnceCommand` in a loop. On stop it takes no new run and waits for its runs up to `asf.worker.shutdown-limit`, then interrupts the rest (an interrupted run is not reported)
- `WorkerProperties`: `asf.worker.*`

## Rules

- `TracedToolbox` and `TracedLlmApi` wrap the ports for the spans of the agent loop, its model calls and tool calls: names, sizes and token counts, never content.
- Its web server serves liveness and readiness only, on `ASF_MANAGEMENT_PORT` (9084); ready while the control plane answers. It offers no API, so add no controller.
- No database, no model credentials and no API.
- It signs its calls to the control plane and the LLM gateway with the private key in `ASF_SERVICE_KEY_FILE` (`.asf/keys/agent-worker.key`) and does not start without it. The tool gateway gets the run token instead.
- It has no agent settings: the prompt comes with the claim.

- A model call has two limits: `asf.worker.model-timeout` (60m) for the whole call, and `asf.worker.model-idle-timeout` (45s) for silence once the gateway has started to send an event stream. The idle limit does not cover the time before the stream starts, so a gateway that freezes in the first heartbeat interval of a call is noticed only by the whole limit.
- `asf.worker.shutdown-limit` (`ASF_WORKER_SHUTDOWN_LIMIT`, `1h`) must be above zero, and `spring.lifecycle.timeout-per-shutdown-phase` (`ASF_WORKER_SHUTDOWN_TIMEOUT`) and any stop grace period of a container platform longer than it; the worker does not start otherwise.

## Dependencies

- Uses: `asf-agent-worker-core`, `asf-agent-worker-adapter-mcp`, `asf-agent-execution-client`, `asf-llm-gateway-client`, `asf-platform-security`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-agent-worker/asf-agent-worker-runtime -am` (`IdentityTest`: no start without its key; `WorkerPoolTest`: the drain); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).
