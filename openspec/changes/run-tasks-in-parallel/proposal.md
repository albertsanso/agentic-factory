# Proposal

## Why

A work item is one task for one Coder. Larger work cannot be split into tasks with dependencies, and nothing can run side by side.

## What Changes

- Add a Planner that splits work into tasks.
- Run independent tasks at the same time and bring their changes together.

## Capabilities

### New Capabilities

- `task-planning`: splitting and parallel execution of work

### Modified Capabilities

None.

## Impact

- **Affected:** `WorkflowInterpreter`, `DeliveryWorkflow`, `RunApi.changes` (which assumes one line of changes per work item).
- **Roadmap phase:** 3
- **Depends on:** `specify-intents`, `configure-workflows`
