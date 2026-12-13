# asf-work-management-api

What other projects may call and consume.

## Contents

- `WorkItemApi`: find, enter stage, complete, block
- `WorkItemView`, `WorkItemStatus`: `RECEIVED`, `IN_PROGRESS`, `BLOCKED`, `DONE`
- `IntentReceived`: domain event

## Rules

- Every `WorkItemApi` transition must stay idempotent: the orchestrator repeats steps.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-dbos`, `asf-work-management-adapter-api`, `asf-work-management-persistence`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
