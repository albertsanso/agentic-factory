# Proposal

## Why

A new prompt or model goes live at the next restart, without any measure of whether it is better or worse.

## What Changes

- Run suites of golden tasks against an agent version.
- Compare the scores with the version in use.
- Release new versions to a small share of the work first.
- Let a version work in the shadow, without effect on real work.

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
- Who promotes a canary? The overview lets the registry do it; the [mockups](../../../docs/requirements/portal-screens.md) have a button. `add-agent-console` assumes that a person promotes and that falling back is automatic.
