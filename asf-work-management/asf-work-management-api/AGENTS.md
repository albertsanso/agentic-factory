# asf-work-management-api

What other projects may call and consume.

## Contents

- `WorkItemApi`: find, enter stage, rework, await approval, request changes, await delivery, complete, block
- `WorkItemView` (with the clarifications of people, answers or requested changes, the count of rework rounds, the workflow version and the requester), `WorkItemStatus`: `RECEIVED`, `IN_PROGRESS`, `BLOCKED`, `PAUSED`, `AWAITING_APPROVAL`, `DELIVERING`, `DONE`, `CANCELLED`
- `IntentReceived`, `StageRequested`, `DeliveryRequested`, `WorkItemCancelled`: domain events

## Rules

- Every `WorkItemApi` transition must stay idempotent: the orchestrator repeats steps.
- Every transition names the run that caused it: events arrive late, so it has no effect if the work item waits for another run.
- `awaitDelivery` answers whether delivery may start, as the others do.
- `enterStage`, `rework`, `requestChanges` and `awaitApproval` answer whether the run may be requested; a repeated call gives the same answer.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-dbos`, `asf-work-management-adapter-api`, `asf-work-management-persistence`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
