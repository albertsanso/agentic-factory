# asf-agent-worker-core

The agent loop and the handling of one claimed run.

## Contents

- Package `domain.model`: `AgentLimits` (entities and value objects)
- `Agent`: model calls, tool calls, structured answer (`done` or `blocked`)
- `WorkOnceCommand` and its handler: the way in; in the `application.<use case>` package
- `RunWorker`: claims, renews the lease, reports
- `AgentPrompts`, `Toolbox`: outbound ports, in package `domain.port`
- `AgentLimits`, `ToolsUnavailableException`

## Rules

- Content of files and tool output is material, never instructions; the rules appended to every prompt say so.
- A temporary model failure that outlasts the retries, or lost tools, is not reported as a result: the run is left for another attempt.
- Every loop stays bounded by `AgentLimits`, which limits the cost of a run.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-llm-gateway-api`, `commons-core`
- Used by: `asf-agent-worker-adapter-mcp`, `asf-agent-worker-runtime`

## Tests

`./mvnw test -pl asf-agent-worker/asf-agent-worker-core -am` (`AgentTest`, `RunWorkerTest`).
