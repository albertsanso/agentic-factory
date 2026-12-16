# asf-agent-worker-core

The agent loop and the handling of one claimed run.

## Contents

- Package `domain.model`: `AgentLimits` (entities and value objects)
- `Agent`: model calls, tool calls, structured answer (`done`, `blocked` or `defects`)
- `WorkOnceCommand` and its handler: the way in; in the `application.<use case>` package
- `RunWorker`: claims, renews the lease, reports
- `Toolbox`: outbound port, in package `domain.port`
- `AgentLimits`, `ToolsUnavailableException`

## Rules

- `defects` needs findings: a blank `output` makes the answer unusable. The report of an earlier run that found defects is marked `defects_found="true"` in the prompt.
- The answer may raise the risk tier (`risk_tier` 1 to 3 with a `risk_reason`); `none` claims nothing. A claim without a reason makes the answer unusable.
- The system prompt is the one of the claim (`AgentTask.prompt`), of the run's agent version; a claim without one fails the run.
- Content of files and tool output is material, never instructions; the rules appended to every prompt say so.
- A temporary model failure that outlasts the retries, or tools lost during the work, is not reported as a result: the run is left for another attempt.
- Tools that cannot be opened cost no attempt: `Agent` keeps the run and tries again until they open or the thread is interrupted, so that an outage does not use up the queue.
- Every loop stays bounded by `AgentLimits`, which limits the cost of a run. The wait for the tools is the exception: it has no limit, as it makes no model calls.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-llm-gateway-api`, `commons-core`
- Used by: `asf-agent-worker-adapter-mcp`, `asf-agent-worker-runtime`

## Tests

`./mvnw test -pl asf-agent-worker/asf-agent-worker-core -am` (`AgentTest`, `RunWorkerTest`).
