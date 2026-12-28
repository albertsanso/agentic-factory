# asf-agent-execution-api

Contract of runs, one interface per kind of caller.

## Contents

- `RunApi`: for the orchestrator, change delivery and quality (`requestTrial`: a run without a work item, with a given version and starting commit; request a run, cancel the runs of a work item, `importChange`: make a branch the starting point of later runs, read the newest changes). A `CodeChange` holds its patch as a `Patch`, and its digest is over those bytes
- `RunApi.requestMerge` with the events `TaskMerged`, `TaskMergeConflict` (with the files) and `TaskMergeFailed`: brings the change of a run of a task into that of the work item; one merge of a work item at a time. `AgentTask.task` and `merge`: the task that a run works on, and the merge whose conflict it resolves
- `RunApi.requestProposal` with `ProposalEnded`: a run that proposes the scope of an iteration, without a work item, a repository or a sandbox; `StageResults.scopeProposal` with `ScopeProposal`: what it answered
- `StageResults.plan` with `Plan`: the latest plan, with the commit that it was made on
- `RunAccess.startingMerge` with `CodeMerge`: what the sandbox of a run that resolves a conflict merges; the grant only says that there is something (`ChangeReference.merge`)
- `RunQueue`: for agent workers (claim, renew, finish)
- `RunAccess`: for the tool gateway (who is behind a token, and the content of its starting change set, fetched once with `startingChange`)
- `ToolCallLedger` with `ToolCallRequest`, `ToolCallAnswer`, `ToolCallReport` (with `EgressRequestReport`s: the requests that left the sandbox while the tool ran): for the tool gateway (may a call run, and how did it end)
- `ExternalToolRegistry` with `ToolServerObservation` and `ExternalToolDefinition`: for the tool gateway (what the external servers show, and an approved definition by its digest); `ExternalToolGrant`: in a `RunGrant`; events `ExternalToolWithheld`, `ExternalToolApproved`, `ExternalToolWithdrawn` (name and digests, never the text of a server or a reason)
- `ContextPackLedger` with `ContextPackReport`: for the tool gateway (which parts of which commit an attempt is given, or why none; never the content). Only the first report of an attempt counts
- `AgentReleases`: for quality (the released version of a role, and why no run may use a version)
- `AgentCanaryStarted`, `AgentCanaryEnded` (outcome, exceeded limit and figures; no actor if it fell back): events for the journal, without repositories or reasons
- `RunResult.Failed.question`: the agent answered that it is blocked, which is how it asks people; false from a worker that does not tell
- `RunModels`: for governance (the model and effort of a run, which it answers the LLM gateway with)
- `RunCosts`: for governance (what a run and a work item cost so far; `repeats` names the run that a replay repeats) and, for many work items at once, for their list. `byRole` splits it by agent role, for the comparison of a draft of a workflow
- `StageResults`: for governance (the changes, the latest report of each stage and the highest `RiskClaim`) and quality (`previousChange`, `importedChange`)
- `UsageLedger` with `ModelCallUsage`: for the LLM gateway (what a model call used and cost, and the kind and place of what it redacted, never the value); a report or event without the list of redactions reads as having none. A `ModelCallUsage` may also carry a `Content` (attempt, position of its first turn, JSON `body`, or `omitted` with the reason) for the transcript; a report without one reads as having none, and `ModelUsageRecorded` never holds it
- `ReportType`: the type of the report that a claimed run must produce, with its schema; `ChangeReference`: names a change set (base commit, SHA-256, `threeWay`) without its content; `RunNotHeldException`: the token does not belong to the attempt that was named
- `ClaimedRun`, `RunGrant`, `ToolRule`, `AgentTask`, `StageOutput`, `CodeChange`, `RunResult`, `RiskClaim`
- Events: `RunStarted` (with role and agent version of the attempt), `RunCompleted`, `RunFailed`, `DefectsFound`, `ModelUsageRecorded` (with `contentSha256`, the hash of the recorded content, null when the call has none, so that it outlives the transcript), `TranscriptRead` (who read which run), `ToolInvoked`, `AgentVersionReleased` (without the reason), `AgentVersionPublished` (with the names of the changed settings), `AgentVersionApproved`, `AgentVersionDeclined`, `TrialEnded` (in place of the three events of a run of a work item), `ReplayRequested`, `ReplayStopped` and `ReplayEnded` (of a replay, whose own ID stands for a work item)
- `FailureCause` (`AGENT`, `FACTORY`): whose failure a `RunResult.Failed` is; a worker of an older release sends none, which is `FACTORY`
- `StageResults.agentReports` with `AgentReport`: the latest report of each stage taken apart, for change delivery

- `StageResults.specifications` with `Specification`: every version of the specification of a work item, numbered from 1, with the coverage of its criteria, for governance, the orchestrator and change delivery

## Rules

- Content of model calls (`ModelCallUsage.Content`) is stored as bytes and never read or validated on the way: no event, log or trace may hold it.
- `RunCompleted`, `RunFailed` and `DefectsFound` carry the agent role and the number of attempts; both are null in an event of an older release.
- `task` in `RunStarted`, `RunCompleted`, `RunFailed` and `DefectsFound` is null for a run of a whole stage and in an event of an older release. Such an event is about a task and never about the stage.
- The risk of a `RunResult` is optional: workers of an older release do not send it.
- `AgentTask.prompt` is set only in a claim; `RunGrant` holds the tools, limit, rules and context limit (`contextTokens`, 0 for none, also from an older control plane) of the run's agent version.
- A `RunGrant` holds no change content, only a `ChangeReference`. Its `token` is set by the receiver from the token it asked with, never sent by the control plane, and left out of `toString()`.
- `ClaimedRun.report` and `RunResult.report` are null in a message of an older release. Without a `report`, the control plane makes it from `output` (`{"output": ..., "defectsFound": ...}`).
- `CodeChange.digest()` identifies a change. Approvals name it, so never change how it is computed. `threeWay` marks an imported change that a sandbox applies with a three-way merge, and is no part of the digest. It is a `Boolean` that the record turns into `false` when it is missing, as older releases send no such field: Jackson refuses a missing primitive.
- `attempt` identifies a claim: calls for an ended or replaced claim have no effect.
- `ToolInvoked` holds sizes and hashes, never the content of arguments or results. Keep it so.
- Requesting the same `RunId` twice must stay harmless, and so must reporting the same call ID.
- `RunResult.DefectsFound` is not a failure: the agent did its job and the work it checked is wrong. A `StageOutput` says whether its run ended that way.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-adapter-api`, `asf-agent-execution-client`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`, `asf-agent-worker-core`, `asf-llm-gateway-core`, `asf-orchestrator-dbos`, `asf-tool-gateway-core`

## Tests

`./mvnw test -pl asf-agent-execution/asf-agent-execution-api -am` (`CodeChangeTest`). Also covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
