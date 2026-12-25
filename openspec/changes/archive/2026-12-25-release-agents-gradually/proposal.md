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

- `agent-registry`: new work of the repositories that a canary names gets its version instead of the released one, and releasing that version ends the canary

## Impact

- **Affected:** `asf-agent-execution` (choice of the version for new work, state and figures of a canary), `asf-orchestrator` and `asf-work-management` (which roles used up the rework rounds of a blocked work item), `asf-agent-worker` (marks a failure that is a question to people), `asf-control-plane-runtime`. The portal does not change; `add-agent-console` shows canaries.
- **Roadmap phase:** 3
- **Depends on:** `evaluate-agents`
- **Decided:** People release a version; falling back is automatic.
- **Decided:** The work is chosen by repository, not by risk tier as in the overview. A work item gets its agent versions before its first run, and its tier is known only from the finished change.
- **Decided:** Falling back reacts only to clear failures. Telling a 10-point difference in accepted pull requests from chance takes about 300 work items per version, so small differences are for people to judge.
- **Decided:** A canary is judged from 10 work items on, and ends when more than 40% of them were blocked, more than 30% of its runs failed, or their average cost is above the amount that its operator stated. The number and the two shares are settings; the [design](design.md) shows what they catch.
- **Decided:** No answer that an agent is `blocked` counts, whatever its role: that is how agents ask people, and nothing tells a question from giving up.
- **Decided:** A role without a suite can have a canary with a stated reason, as it can have a release.
