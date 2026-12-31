# asf-agent-worker-core

The agent loop and the handling of one claimed run.

## Contents

- Package `domain.model`: `AgentLimits` (entities and value objects)
- `Agent`: model calls, tool calls, structured answer (`done`, `blocked` or `defects`)
- `ReportSchema`: the JSON Schema of the report that the claim names, as the shape of the `report` field of the answer and as the check of it. The shape goes without the bounds that Claude's structured outputs refuse (`maxItems`, numeric bounds); the check holds the report to them
- `WorkOnceCommand` and its handler: the way in; in the `application.<use case>` package
- `RunWorker`: claims, renews the lease while the agent works and, from a task of its own, until the result is reported (the control plane collects the changes meanwhile, which can take longer than the lease); a refused renewal ends the renewing but not the report; the pause between tries to report is a constructor parameter, for tests
- `Toolbox`: outbound port, in package `domain.port`
- `AgentLimits`, `ToolsUnavailableException`

## Rules

- The context pack (`Toolbox.Session.contextPack`, with the instructions of the run) is asked for before the first model call, and placed after the task and before the earlier reports. The request creates the sandbox, so it fails while the tool gateway, the execution service or the control plane is down. `Agent` then keeps the run and asks again, as for the opening of the tools, but for at most `AgentLimits.packWait` (5 minutes): a sandbox that can never be created looks the same. After that no model call is made and the run is left for another attempt. Without the wait a worker gives up each run it claims within milliseconds, and a restart of execution uses up the attempts of the whole queue.

- The claim names the type of the report (`ClaimedRun.report`). The answer then has a `report` that follows its schema, in place of the `output` text: one that breaks it, or that contradicts the outcome through a `defectsFound` field, is answered with a request to repair it and counts as an unusable answer against `MAX_UNUSABLE_ANSWERS`; the run fails with the schema error in its reason after the second. A `blocked` answer needs no valid report. The control plane checks the report again. Without a type in the claim (an older control plane) the answer has `output`, as before.
- `defects` needs findings: a blank report text makes the answer unusable. The report of an earlier run that found defects is marked `defects_found="true"` in the prompt.
- The answer may raise the risk tier (`risk_tier` 1 to 3 with a `risk_reason`); `none` claims nothing. A claim without a reason makes the answer unusable.
- The system prompt is the one of the claim (`AgentTask.prompt`), of the run's agent version; a claim without one fails the run.
- Content of files and tool output is material, never instructions; the rules appended to every prompt say so. They also explain `[redacted:...]` placeholders: the LLM gateway withholds secrets from the model, which must use a placeholder unchanged, and tool calls get the real value back.
- A temporary model failure that outlasts the retries, or tools lost during the work, is not reported as a result: the run is left for another attempt.
- Every request to the LLM gateway names the attempt of the claim, so that the transcript of the call lands in the right attempt.
- Tools that cannot be opened cost no attempt: `Agent` keeps the run and tries again until they open or the thread is interrupted, so that an outage does not use up the queue.
- Every request says `mayCompact`. After `COMPACTED` the summary is appended, then the same user message with which the conversation started (task, context pack, reports of earlier stages, stage); nothing is removed, as the gateway needs every turn. After `NOT_COMPACTED` nothing is appended, and the next ten calls do not allow a summary. Both count as model calls, neither as an unusable answer.
- A failed run says whose failure it is (`FailureCause`): `AGENT` when the agent is blocked, the model declines, the answers stay unusable, the model calls are used up or the gateway answers that the budget is used up; `FACTORY` for a claim without a prompt, any other failure of the model and errors of the worker. A blocked agent also sets `question`, as that is how it asks people.
- Every loop stays bounded by `AgentLimits`, which limits the cost of a run. The wait for the tools to open is the exception: it has no limit, as it makes no model calls.

- The rules ask for a `summary` of one or two sentences, except for questions: a blocked run gives them in full there, as a person answers that text.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-llm-gateway-api`, `commons-core`, `json-schema-validator`
- Used by: `asf-agent-worker-adapter-mcp`, `asf-agent-worker-runtime`

## Tests

`./mvnw test -pl asf-agent-worker/asf-agent-worker-core -am` (`AgentTest`, which also covers the typed report and its repair, `RunWorkerTest`).
