# Tasks

## 1. Storing what has to be removed

- [x] 1.1 Record `AttemptEndedEvent` in `Run` when a claim replaces an attempt, when a run ends and when a claimed run is cancelled; verify with `RunTest` that each names the attempt that ended, and that a first claim and the cancelling of a queued run record none
- [x] 1.2 Add `V12__sandbox_removal.sql` and have `RunRepositoryJpa` store the event as a row, due after 30 seconds, instead of appending it to the outbox; verify in `FirstSliceTest` that each of the four ways to end a claim leaves a row, also without an opened workspace, and that the outbox holds no such event
- [x] 1.3 Add the port `SandboxRemovalRepository` and its implementation in `persistence.sandboxremoval`: take the next due row and move it 30 seconds ahead, and note a successful removal; verify with a test against PostgreSQL that a taken row is not taken again before it is due, that two callers at once take different rows, and that a removal noted within two minutes keeps the row until then while a later one deletes it
- [x] 1.4 Update the `AGENTS.md` of `asf-agent-execution-core` and `asf-agent-execution-persistence`; verify that they name the event, the port and the table, and say that the event does not go to the outbox

## 2. Trying again

- [x] 2.1 Have `SandboxCleaner` note a successful removal and say in its log line that a failed one is tried again; verify with a unit test that a failure notes nothing and does not reach the caller
- [x] 2.2 Add `RemoveSandboxesCommand` and its handler, and register it in `BusConfiguration`; verify with `RemoveSandboxesCommandHandlerTest` that it removes every due sandbox, stops at the first failure and takes the others at the next command
- [x] 2.3 Add `SandboxRemovalSweep` with `asf.sandbox-removals.sweep-interval` (15s) at a fixed rate, refusing zero or less; verify with a test that such a setting stops the start
- [x] 2.4 Verify in `FirstSliceTest` that a sandbox is removed after the execution process was down when its claim ended, that a row left by a control plane that stopped before the removal is worked off, and that events are still delivered while a removal by the sweep hangs; adapt tests that expect exactly one removal
- [x] 2.5 Verify in `FirstSliceTest` that a sandbox is removed once more two minutes after its claim ended, by moving the times of its row back
- [x] 2.6 Update the `AGENTS.md` of `asf-agent-execution-core` and `asf-control-plane-runtime`; verify that they name the command, the sweep and its setting, and no longer say that a failed removal leaves the sandbox to expire

## 3. Checks with all processes

- [x] 3.1 Remove the exception for failed removals from the sandbox check of `RecoveryIT`, with `notRemoved`, and wait up to 3 minutes for the last removal; verify that `./mvnw clean verify -Precovery` passes
- [x] 3.2 Repeat `RecoveryIT` with 300 intents and seed `2863205207272340857`, which left 6 sandboxes behind, and record the result in `docs/verification.md`; verify that no sandbox is left
- [x] 3.3 Verify that `./mvnw clean verify` passes
