# Proposal

## Why

A new prompt or model goes live at the next restart, without any measure of whether it is better or worse.

## What Changes

- Run suites of golden tasks against an agent version.
- Compare the scores with the version in use.
- Release new versions to a small share of the work first.

## Capabilities

### New Capabilities

- `agent-evaluation`: suites, scores and staged release of agent versions

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-quality` modules; eval workflows in `asf-orchestrator-dbos`.
- **Roadmap phase:** 2
- **Depends on:** `add-agent-registry`, `meter-model-usage`

## Open Questions

- Which past tickets can serve as golden tasks?
