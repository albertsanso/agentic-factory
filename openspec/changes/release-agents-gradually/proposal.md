# Proposal

## Why

A suite of golden tasks is small and does not look like real work, so a version that passed its evaluation can still fail in some repositories. Today a release reaches all new work at once.

## What Changes

- Give a new version the work of chosen repositories first, while all other work keeps the version in use.
- Return to the version in use without a person when the new one clearly fails.
- Let a person end the canary by releasing the version or by withdrawing it.

## Capabilities

### New Capabilities

- `agent-canaries`: trying an agent version on part of the real work before its release

### Modified Capabilities

None yet. `evaluate-agents` adds the requirement "New work uses the released version" to `agent-registry`; this change makes an exception to it, and needs a delta for it once `evaluate-agents` is archived.

## Impact

- **Affected:** `asf-agent-execution` (choice of the version for new work, state of a canary), `asf-control-plane-runtime`.
- **Roadmap phase:** 3
- **Depends on:** `evaluate-agents`
- **Decided:** People release a version; falling back is automatic.
- **Decided:** The work is chosen by repository, not by risk tier as in the overview. A work item gets its agent versions before its first run, and its tier is known only from the finished change.
- **Decided:** Falling back reacts only to clear failures. Telling a 10-point difference in accepted pull requests from chance takes about 300 work items per version, so small differences are for people to judge.

## Open Questions

- Which limits for blocked work, failed runs and cost count as a clear failure, and after how many work items?
