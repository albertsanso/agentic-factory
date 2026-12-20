# Proposal

## Why

The control plane tries once to remove a sandbox that no claim needs any more. If the execution process cannot be reached at that moment, it logs that the sandbox is left to expire, and the sandbox keeps its memory until its lifetime (2 hours by default) is over. `RecoveryIT` showed this: with 20 intents and processes killed at random, three of six runs left such sandboxes behind, both of replaced attempts and of runs that had succeeded.

From the code, a control plane that stops between storing a result and removing the sandbox would not remove it either. No test has shown that case.

## What Changes

- Try again to remove a sandbox that no claim needs, until it is gone or has expired, also after a restart of the control plane.
- Also remove a sandbox that was still being created when its claim ended.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `sandbox-lifecycle`: a sandbox that could not be removed is removed later

## Impact

- **Affected:** `Run`, `SandboxCleaner`, the persistence of runs with a new table, and a new sweep in the control plane. `RecoveryIT` then no longer accepts sandboxes that were left to expire.
- **Roadmap phase:** 1
- **Depends on:** nothing. Related to `clean-up-abandoned-sandboxes`, which removes the sandbox of a run that failed for lack of attempts.
