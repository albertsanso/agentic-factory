# asf-work-management-api

What other projects may call and consume.

## Contents

- `WorkItemApi`: find, enter stage, rework, await approval, request changes, await delivery, complete, block; and for work in review: `inReview`, `revise` (feedback returns to a stage), `blockInReview` (the rounds are used up), `merged`, `closed`
- `WorkItemView` (with the clarifications of people, answers or requested changes, the count of rework rounds, the workflow version, the project and the requester), `WorkItemStatus`: `RECEIVED`, `IN_PROGRESS`, `BLOCKED`, `PAUSED`, `AWAITING_APPROVAL`, `DELIVERING`, `IN_REVIEW`, `DONE`, `CANCELLED`; its `inReview` flag and the `Kind` of a clarification (`ANSWER`, `REQUESTED_CHANGE`, `REVIEW`, `CHECKS`, `CONFLICT`)
- `IntentReceived` (with the `requester`, null in events from before it was named), `WorkItemActionTaken` (a person answered, retried, cancelled, paused or resumed, and it took effect; with their name), `StageRequested`, `DeliveryRequested`, `WorkItemCancelled`: domain events
- `ReviewRequested` (with the requester, null when a retry asks for the import again, the repository and the pull request)

## Rules

- Every `WorkItemApi` transition must stay idempotent: the orchestrator repeats steps.
- Every transition names the run that caused it: events arrive late, so it has no effect if the work item waits for another run.
- `awaitDelivery` answers whether delivery may start, as the others do. `revise` answers whether the run may be requested, and applies only in review; `merged` and `closed` need no run, as people decide them.
- `enterStage`, `rework`, `requestChanges` and `awaitApproval` answer whether the run may be requested; a repeated call gives the same answer.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-dbos`, `asf-work-management-adapter-api`, `asf-work-management-persistence`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
