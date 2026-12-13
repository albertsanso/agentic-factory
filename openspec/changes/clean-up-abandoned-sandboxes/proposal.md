# Proposal

## Why

When a run uses up all its attempts, nothing removes its last sandbox, which keeps its memory until its lifetime (2 hours by default) is over. The worker also stops renewing the lease while a finished run's changes are collected, so a slow collection can start a needless new attempt.

## What Changes

- Remove the sandbox of a run that fails because its workers stopped responding.
- Keep the claim of a run alive while its changes are being collected.

## Capabilities

### New Capabilities

- `sandbox-lifecycle`: when sandboxes are removed and how that relates to run claims

### Modified Capabilities

None.

## Impact

- **Affected:** `RunService`, `JdbcRunRepository.failExhausted`, `RunWorker`.
- **Roadmap phase:** 1
- **Depends on:** nothing
