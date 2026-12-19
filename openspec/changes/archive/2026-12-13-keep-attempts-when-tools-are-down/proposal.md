# Proposal

## Why

A worker claims a run before it knows that it can reach its tool gateway. When it cannot, it gives the run up at once, which costs the run an attempt, and claims the next one. So a tool gateway that is down for a few seconds works through the whole queue, and runs fail without an agent ever having worked on them.

`RecoveryIT` showed this with 300 intents: workers gave up runs 913 times because they could not open the tools, each within a second of claiming. 238 of the 300 work items ended blocked. Of these, 215 had lost two or three attempts this way, 129 of them all three.

## What Changes

- A worker that cannot reach the tools neither uses up the attempts of runs nor goes on to claim more of them until the tools answer again.

## Capabilities

### New Capabilities

- `run-attempts`: what costs a run one of its attempts

### Modified Capabilities

None.

## Impact

- **Affected:** `Agent` in `asf-agent-worker-core` and the module's `AGENTS.md`; `DeliveryIT`; `docs/verification.md`.
- **Roadmap phase:** 1
- **Depends on:** nothing
