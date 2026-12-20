# Proposal

## Why

When a run uses up all its attempts, nothing removes its last sandbox, which keeps its memory until its lifetime (2 hours by default) is over. Such a run also fails only when a worker asks for work: if all workers are gone or busy, it stays `RUNNING`, and its work item is not blocked.

The worker stops renewing the lease while a finished run's changes are collected, so a slow collection can start a needless new attempt, or fail the run if it was on its last one.

## What Changes

- Fail runs that used up their attempts at an interval, whether or not a worker asks for work, and no longer as part of a claim.
- Remove the sandbox of a run that fails this way.
- Keep the claim of a run alive while its worker reports the result, which includes collecting the changes.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `sandbox-lifecycle`: when the sandbox of an exhausted run is removed, and that collecting changes does not lose the claim

## Impact

- **Affected:** `ClaimRunCommandHandler`, a new command and handler that fail exhausted runs, a new sweep and `BusConfiguration` in the control plane, `RunWorker`. `RecoveryIT` then no longer accepts sandboxes of runs that used up their attempts.
- **Configuration:** a new setting `asf.exhausted-runs.sweep-interval` (15 seconds).
- **Roadmap phase:** 1
- **Depends on:** nothing. Related to `retry-failed-sandbox-removal`, which tries a failed removal again.
