# Proposal

## Why

A blocked work item stays blocked. When an agent asks a question, or a run fails for a temporary reason, the only way on is a new intent that starts from nothing.

## What Changes

- Answer the question of a blocked agent and continue the same stage. The answer also reaches later stages.
- Retry a blocked stage.
- Cancel a work item that is not done, and stop its run.
- Pause a work item and resume it later.

Not included:

- Returning work to an earlier stage. If the Tester is blocked by a defect, an answer or a retry runs the Tester again, not the Coder. That is `loop-back-failed-verification`.
- Checking who may act. Until `authenticate-services`, anyone who reaches the API can.
- Retrying without a person.

## Capabilities

### New Capabilities

- `work-item-recovery`: answering, retrying, pausing and cancelling work

### Modified Capabilities

None.

## Impact

- **Affected:** `WorkItem` and its storage (migration), `WorkItemController`, `WorkItemApi`, `Trigger`/`WorkflowInterpreter`, `DeliveryWorkflow` (its steps change, so `dbos.application.version` does too), `WorkflowStarter`, `Run`, `RunApi`, and the wiring in the control plane; README. Adds the state `Cancelled` from the overview's lifecycle, and `Paused`, which only the work item screen of the [mockups](../../../docs/requirements/portal-screens.md) shows.
- **Roadmap phase:** 1
- **Depends on:** nothing
