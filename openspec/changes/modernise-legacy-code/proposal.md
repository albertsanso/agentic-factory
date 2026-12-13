# Proposal

## Why

Large migrations (UC-08) need many small steps that keep the product working. The factory has no workflow for that and no way to prove that behaviour stays the same.

## What Changes

- Run an approved migration plan as a series of small pull requests.
- Show with tests that each step keeps the behaviour.

## Capabilities

### New Capabilities

- `code-migration`: incremental migrations with proof of equivalence

### Modified Capabilities

None.

## Impact

- **Affected:** Migration workflow, `config/agents/`.
- **Roadmap phase:** 4
- **Depends on:** `run-tasks-in-parallel`, `add-review-agents`, `deliver-pull-requests`
