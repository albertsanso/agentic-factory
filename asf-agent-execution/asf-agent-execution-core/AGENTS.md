# asf-agent-execution-core

The `Run` and `ModelCall` aggregates and their use cases: leases, attempts, tokens, collecting changes and usage.

## Contents

- Package `domain.model`: `ModelCall`, `ModelUsage`, `Run`, `RunChanges`, `RunOutcome`, `RunStatus`, `RunTask`, `StageReport`, `UsageLine` (entities and value objects)
- `Run`, `RunStatus`: aggregate root that owns the lifecycle of a run
- `ModelCall`: aggregate root for one answered model call, with a `ModelUsage` per model that attempted it
- `ModelUsageRecordedEvent`: recorded by `ModelCall`
- `RunStartedEvent`, `RunCompletedEvent`, `RunFailedEvent`, `DefectsFoundEvent`: recorded by `Run`; in package `domain.event`
- `RequestRunCommand`, `ClaimRunCommand`, `RenewLeaseCommand`, `OpenWorkspaceCommand`, `FinishRunCommand`, `CancelRunsCommand`, `FindTokenGrantQuery`, `FindChangesQuery`, `ImportChangeCommand`, `RecordModelCallCommand`, `FindUsageQuery`, `FindRunCostQuery`, `FindWorkItemCostQuery`, `FindStageResultsQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `RunTask`, `RunOutcome`, `RunChanges`, `StageReport`, `RunClaim`, `TokenGrant`, `UsageReport`, `Cost`, `RunCostReport`, `StageResultsReport`, `RiskClaim`: values they carry
- `SandboxCleaner`: destroys sandboxes that no claim needs
- `RunTimeline`: outbound port that hears when attempts and runs end, for traces; in package `domain.port`
- `RunRepository`: outbound port; it also publishes the events that a run recorded; in package `domain.port`
- `ModelCallRepository`: outbound port; stores a call once and publishes its event; in package `domain.port`
- `RunToken`: creates and hashes run tokens

## Rules

- Does not depend on `asf-agent-execution-api`; adapters translate.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- State changes go through `Run` methods. What a claim asks for is guarded by `Run.isHeldBy` (attempt and status `RUNNING`): keep that guard.
- Only the hash of a token is stored.
- A run that succeeded or found defects may carry a `RiskClaim`; a failed one claims nothing. The highest claim of a work item counts, also one of an earlier run.
- `ModelCall` is not part of `Run`: usage is accepted whatever the state of the run, without its lock.
- A run ends `SUCCEEDED`, `FAILED` or `DEFECTS_FOUND`. A run that found defects keeps its report and changes like one that succeeded.
- On success or found defects the changes are read from the sandbox, never taken from the agent. A `REJECTED` collection fails the run; other sandbox errors leave the run open so it can be reported or claimed again.
- Claiming a later attempt destroys the sandbox of the previous one.
- The handlers tell `RunTimeline` after the change is stored, once for each change: `claim` (a replaced or given-up attempt), `finish` and `cancel`. `Run` keeps `queuedAt` and `claimedAt` for it; both may be null.
- `FindChangesQuery` answers with the newest of the changes of finished runs and the imported ones (`importChange`, once per import ID). The next run starts from it; the reports of the stages come from runs only.
- Cancelling ends queued and running runs without an event and then destroys the sandbox of the current attempt. A `CANCELLED` run has no result.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-execution-api`, `commons-core`
- Used by: `asf-agent-execution-adapter-api`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`

## Tests

`./mvnw test -pl asf-agent-execution/asf-agent-execution-core -am` (`RunTest`, `FinishRunCommandHandlerTest`, `CancelRunsCommandHandlerTest`, `RecordModelCallCommandHandlerTest`).
