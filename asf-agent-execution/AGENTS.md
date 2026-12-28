# asf-agent-execution

Bounded context that owns the agent registry and runs: the published versions of agents and which work item uses which, which version of a role is released and which one a canary tries on part of the work, queueing, claiming with a lease, run tokens, results, the collected code changes, the usage and cost of their model calls, their tool calls, what each attempt was given about its repository, the requests that left their sandboxes through its egress proxy, and their transcripts, the traces that are computed from all of this, replays of runs, and the registry of external tools with their approvals. Runs inside the control plane.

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

The orchestrator requests and cancels runs (`RunApi`), a worker claims and finishes it (`RunQueue`), the tool gateway resolves its token (`RunAccess`) and has each tool call admitted and recorded (`ToolCallLedger`, with the egress requests that the call caused), and the LLM gateway reports what each model call used and said (`UsageLedger`; what it said is the transcript, which only operators and auditors read and which is deleted after the work item ended), governance asks what runs cost (`RunCosts`), what they produced (`StageResults`) and which model a run uses (`RunModels`). Each is served by an adapter that pushes commands and queries: `RunApi`, `RunCosts`, `RunModels` and `StageResults` in process by `asf-agent-execution-adapter-api`, the others over HTTP.

Egress requests (table `egress_request`: run, attempt, sequence, host, port, `ALLOWED` or `REFUSED`, reason, and the tool call if known) come from the proxy of a sandbox: with the report of the tool call that caused them, or, for those it did not return, when the control plane ends an attempt or removes a sandbox (`SandboxApi.egress`). They are unique by run, attempt and sequence, so a repeat changes nothing. Nothing acts on them yet; they can be queried.

What a run produces is not kept on the run: its report and its changes are stored as artifacts in `asf-knowledge`, and `StageResults`, the patch download, the claim (the reports before it) and the grant read them from there. A grant names its starting change set (`ChangeReference`) and holds none of its content; the tool gateway fetches that once, when it opens the sandbox, with `RunAccess.startingChange`. The run still keeps `output`; `run.patch`, `run.base_commit` and `imported_change` are no longer written, and their columns stay only for upgrades that skip a release. A run can work on one task of a plan (`AgentTask.task`). It is pinned to the state it starts from (`RunStart`), and its change is stored apart, as a `task-change-set` of the stage `<stage>/<task>`, until a `TaskMerge` makes it part of the `change-set` of the work item. So whoever reads changes sees only the combined one. A conflict becomes a run of its own that starts from the same merge.

External tools have their registry here (`ExternalTool`), as this context owns which tools a run may use: the tool gateway reports what each server shows (`ExternalToolRegistry`), a security approver approves a definition by its digest, and the grant of each run says of each external tool of its version whether it is offered or why not (`RunGrant.externalTools`). Operators may withdraw.

A patch is bytes everywhere (`Patch`), over HTTP an `application/octet-stream` body, and the content of a `change-set@2.0.0`.

The control plane reads the agent definitions from files and publishes them. What each process needs of the version of a run travels with what it asks anyway: the prompt and the type of the report, with its schema, with the claim, the tools, limit and rules with the `RunGrant`, the model and effort with the answer of the budget check.

## Builds

`diagnosis` is an artifact type of its own: no later run reads it, and its agent cannot report defects (`StageResults.diagnosis`).
