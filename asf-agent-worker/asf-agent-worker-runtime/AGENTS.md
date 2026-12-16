# asf-agent-worker-runtime

Spring Boot process. Its web server answers health only.

## Contents

- `AgentWorkerApplication`: wiring
- `WorkerPool`: parallel workers; pushes `WorkOnceCommand` in a loop
- `PromptDirectory`: reads `<role>/prompt.md`
- `WorkerProperties`: `asf.worker.*`

## Rules

- `TracedToolbox` and `TracedLlmApi` wrap the ports for the spans of the agent loop, its model calls and tool calls: names, sizes and token counts, never content.
- Its web server serves liveness and readiness only, on `ASF_MANAGEMENT_PORT` (9084); ready while the control plane answers. It offers no API, so add no controller.
- No database, no model credentials and no API.
- It signs its calls to the control plane and the LLM gateway with the private key in `ASF_SERVICE_KEY_FILE` (`.asf/keys/agent-worker.key`) and does not start without it. The tool gateway gets the run token instead.
- Prompts are read at startup from `config/agents`.

## Dependencies

- Uses: `asf-agent-worker-core`, `asf-agent-worker-adapter-mcp`, `asf-agent-execution-client`, `asf-llm-gateway-client`, `asf-platform-security`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-agent-worker/asf-agent-worker-runtime -am` (`IdentityTest`: no start without its key); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).
