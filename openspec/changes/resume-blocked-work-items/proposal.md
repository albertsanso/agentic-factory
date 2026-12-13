# Proposal

## Why

A blocked work item stays blocked. When an agent asks a question, or a run fails for a temporary reason, the only way on is a new intent that starts from nothing.

## What Changes

- Answer the question of a blocked agent and continue the same stage.
- Retry a blocked stage, or cancel the work item.
- Pause a work item and resume it later.

## Capabilities

### New Capabilities

- `work-item-recovery`: answering, retrying, pausing and cancelling work

### Modified Capabilities

None.

## Impact

- **Affected:** `WorkItem`, `WorkItemController`, `Trigger`/`WorkflowInterpreter`, `RunApi`. Adds the state `Cancelled` from the overview's lifecycle, and `Paused`, which only the work item screen of the [mockups](../../../docs/requirements/portal-screens.md) shows.
- **Roadmap phase:** 1
- **Depends on:** nothing
