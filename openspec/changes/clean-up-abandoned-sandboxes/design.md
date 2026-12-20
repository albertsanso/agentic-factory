# Design

## Context

See [proposal.md](proposal.md) for the motivation.

- `ClaimRunCommandHandler` fails exhausted runs (`RunRepository.updateExhausted`) before it looks for the next run. Workers claim only while they have a free slot.
- `RunWorker` renews the lease every third of it while the agent works. `report` then blocks until the control plane answers, and tries up to 5 times. The control plane collects the changes within that request, with two Git commands of up to 2 minutes each; the lease is 60 seconds.
- `FinishRunCommandHandler` collects outside a transaction, so a renewal does not wait for it. It stores the result before it removes the sandbox.
- A sandbox that the tool gateway is still creating when its claim ends is destroyed by the tool gateway (`Workspace`).

## Goals / Non-Goals

**Goals:**

- One place fails exhausted runs, and it does not depend on workers.
- A slow or unreachable execution process delays neither claims of other runs nor the delivery of events.

**Non-Goals:**

- Trying a failed removal again, or after a restart of the control plane: `retry-failed-sandbox-removal`.
- The sandbox of a replaced attempt. Its removal stays in the claim, where a slow one uses up part of the new lease.

## Decisions

### Exhausted runs are failed by a command of their own, at an interval

`FailExhaustedRunsCommand` (package `application.failexhaustedruns`) takes over what the claim did: `updateExhausted` with `Run.giveUp`, deleting the tool results and telling `RunTimeline`. After that, outside the transaction, it destroys the sandbox of each run's last attempt through `SandboxCleaner`. It does so whether or not `workspaceOpened` is set, because a sandbox may exist before the flag does, and removing a missing one does nothing.

`ExhaustedRunSweep` in the control plane pushes it every `asf.exhausted-runs.sweep-interval`, 15 seconds by default, which leaves room within the minute of the spec. Zero or less stops the start, as for the other sweeps.

The claim no longer fails runs. *Alternative:* add the removal to the claim. It is one line, but runs would still wait for a worker, and the claiming worker would wait for the removal: up to 5 minutes, the read timeout of the sandbox client.

### The sweep runs at a fixed rate, not with a fixed delay

The control plane uses virtual threads, where Spring runs all `fixedDelay` tasks on one scheduler thread. The outbox relay is one of them, so a removal that hangs would stop the delivery of events. Tasks with `fixedRate` each run on a thread of their own.

Sweeps can then overlap. That is safe: `updateExhausted` skips locked runs, and a run that has failed is not found again.

### The worker renews the lease while it reports

`RunWorker` starts a task on its executor that renews every third of the lease, from before the first try until `report` returns or throws, and ends it in a `finally`. The report itself stays on the worker's thread, so its retries and interruption do not change.

- A refused renewal ends the task but not the report. The result is stored before the sandbox is removed, so a renewal in between is refused although all went well.
- A renewal that fails because the control plane cannot be reached is tried again at the next interval, as while the agent works.
- When all tries to report failed, the renewals end and the lease expires, so another attempt starts as before.

*Alternative:* the control plane extends the lease when it starts to collect. This would also cover a worker that dies meanwhile, but every crash during a collection would then delay the next attempt by the longest time a collection can take.

## Risks / Trade-offs

- [A worker that dies during the collection can still cost an attempt] → Accepted and in the spec. The result counts if it is stored before another claim or the sweep ends the attempt.
- [An exhausted run fails up to 15 seconds later than when an idle worker polled every second] → Small next to a lease of 60 seconds, and the interval can be set.
- [Tests rely on a claim to fail exhausted runs] → `FirstSliceTest` and `RunTracesTest` change to the command or the sweep.
- [The control plane stops between failing a run and removing its sandbox] → The sandbox expires, until `retry-failed-sandbox-removal` covers this.

## Migration Plan

No change to the database, the API between processes or workflow steps, so `dbos.application.version` stays. Control plane and workers can be updated in any order; each half works without the other.
