# Tasks

## 1. Failing exhausted runs

- [x] 1.1 Add `FailExhaustedRunsCommand` and its handler, which fail exhausted runs, delete their tool results, tell `RunTimeline` and then destroy the sandbox of the last attempt; verify with `FailExhaustedRunsCommandHandlerTest` that the sandbox is destroyed after the update, also without an opened workspace, and that the run fails when the removal does
- [x] 1.2 Remove this from `ClaimRunCommandHandler`, register the new handler in `BusConfiguration`, and adapt `RunTracesTest.aRunWhoseWorkersDisappearHasASpanForEachAttempt`; verify that `RunTracesTest` passes
- [x] 1.3 Add `ExhaustedRunSweep` with `asf.exhausted-runs.sweep-interval` (15s) at a fixed rate, refusing zero or less; verify with a test that such a setting stops the start
- [x] 1.4 Change `FirstSliceTest.blocksTheWorkItemWhenEveryAttemptDies` to make no claim after the last attempt, and verify that the work item is blocked and the execution process was asked to remove the sandbox of the last attempt
- [x] 1.5 Verify with a test that events are still delivered while the removal of a sandbox hangs
- [x] 1.6 Update the `AGENTS.md` of `asf-agent-execution-core` and `asf-control-plane-runtime`; verify that they name the command and the sweep and no longer say or imply that a claim fails runs

## 2. Keeping the claim while reporting

- [x] 2.1 Add tests to `RunWorkerTest` for a report that takes longer than the lease, a renewal that is refused during a report, and a report whose tries all fail; verify that the first fails against the current code
- [x] 2.2 Renew the lease while `RunWorker` reports; verify that the tests pass: the lease is renewed, the refused renewal does not end the report, and no renewal follows once reporting has ended
- [x] 2.3 Add a test to `FirstSliceTest` in which the collection outlasts the lease while the claim is renewed, also on the last attempt; verify that the result is stored, no other attempt starts and the run does not fail
- [x] 2.4 Update the `AGENTS.md` of `asf-agent-worker-core`; verify that it says the lease is renewed until the result is reported

## 3. Checks with all processes

- [ ] 3.1 Remove the exception for exhausted runs from the sandbox check of `RecoveryIT`, keeping the one for failed removals, and allow the time of a sweep; verify that `./mvnw clean verify -Precovery` passes
- [ ] 3.2 Verify that `./mvnw clean verify` passes
