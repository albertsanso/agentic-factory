# asf-agent-worker-runtime

Spring Boot process without a web server.

## Contents

- `AgentWorkerApplication`: wiring
- `WorkerPool`: parallel workers; pushes `WorkOnceCommand` in a loop
- `PromptDirectory`: reads `<role>/prompt.md`
- `WorkerProperties`: `asf.worker.*`

## Rules

- No database and no model credentials.
- Prompts are read at startup from `config/agents`.

## Dependencies

- Uses: `asf-agent-worker-core`, `asf-agent-worker-adapter-mcp`, `asf-agent-execution-client`, `asf-llm-gateway-client`
- Used by: `asf-e2e-tests` (test)

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
