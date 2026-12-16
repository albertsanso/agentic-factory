# asf-agent-execution

Bounded context that owns the agent registry and runs: the published versions of agents and which work item uses which, queueing, claiming with a lease, run tokens, results, the collected code changes, the usage and cost of their model calls, and their tool calls. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-agent-execution-api](asf-agent-execution-api/AGENTS.md) | Contract of runs, one interface per kind of caller. |
| [asf-agent-execution-core](asf-agent-execution-core/AGENTS.md) | The `Run`, `ModelCall` and `ToolCall` aggregates and their use cases: leases, attempts, tokens, collecting changes, usage and tool calls. |
| [asf-agent-execution-adapter-api](asf-agent-execution-adapter-api/AGENTS.md) | Serves `RunApi`, `RunCosts`, `RunModels` and `StageResults` in process, through the buses. |
| [asf-agent-execution-persistence](asf-agent-execution-persistence/AGENTS.md) | JPA implementation of the repositories; the run queue is a table. |
| [asf-agent-execution-rest-api](asf-agent-execution-rest-api/AGENTS.md) | HTTP side of the run interfaces, plus the patch download and the usage report. |
| [asf-agent-execution-client](asf-agent-execution-client/AGENTS.md) | HTTP implementation of `RunQueue`, `RunAccess`, `ToolCallLedger` and `UsageLedger` for other processes. |

## How it fits together

The orchestrator requests and cancels runs (`RunApi`), a worker claims and finishes it (`RunQueue`), the tool gateway resolves its token (`RunAccess`) and has each tool call admitted and recorded (`ToolCallLedger`), and the LLM gateway reports what each model call used (`UsageLedger`), governance asks what runs cost (`RunCosts`), what they produced (`StageResults`) and which model a run uses (`RunModels`). Each is served by an adapter that pushes commands and queries: `RunApi`, `RunCosts`, `RunModels` and `StageResults` in process by `asf-agent-execution-adapter-api`, the others over HTTP.

The control plane reads the agent definitions from files and publishes them. What each process needs of the version of a run travels with what it asks anyway: the prompt with the claim, the tools, limit and rules with the `RunGrant`, the model and effort with the answer of the budget check.
