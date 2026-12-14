# asf-agent-execution-api

Contract of runs, one interface per kind of caller.

## Contents

- `RunApi`: for the orchestrator (request a run, cancel the runs of a work item, read changes)
- `RunQueue`: for agent workers (claim, renew, finish)
- `RunAccess`: for the tool gateway (who is behind a token)
- `ClaimedRun`, `RunGrant`, `AgentTask`, `StageOutput`, `CodeChange`, `RunResult`
- Events: `RunStarted`, `RunCompleted`, `RunFailed`, `DefectsFound`

## Rules

- `attempt` identifies a claim: calls for an ended or replaced claim have no effect.
- Requesting the same `RunId` twice must stay harmless.
- `RunResult.DefectsFound` is not a failure: the agent did its job and the work it checked is wrong. A `StageOutput` says whether its run ended that way.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-adapter-api`, `asf-agent-execution-client`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`, `asf-agent-worker-core`, `asf-orchestrator-dbos`, `asf-tool-gateway-core`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
