# Proposal

## Why

The only limit on cost is 100 model calls per run. There is no limit in tokens or money, none per work item, and no way to see what is left.

## What Changes

- Set a budget per run and per work item when work is dispatched.
- Check the rest of the budget before each model call.
- Block the work item and tell the owner when a budget is used up.

## Capabilities

### New Capabilities

- `run-budgets`: cost limits per run and work item

### Modified Capabilities

None.

## Impact

- **Affected:** `CompleteConversationCommandHandler`; new `asf-governance` modules (budget).
- **Roadmap phase:** 1
- **Depends on:** `meter-model-usage`

## Open Questions

- What are the default budgets per role and per work item?
