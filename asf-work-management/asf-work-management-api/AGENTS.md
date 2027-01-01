# asf-work-management-api

What other projects may call and consume.

## Contents

- `WorkItemApi`: find, enter stage, rework, await approval, request changes, await delivery, complete, block; and for work in review: `inReview`, `revise` (feedback returns to a stage), `blockInReview` (the rounds are used up), `merged`, `closed`. `block` and `blockInReview` take the agent roles whose rework rounds were used up, empty for any other reason, and `WorkItemBlocked.roundsUsedBy` publishes them (null if there are none)
- `WorkItemView` (with the clarifications of people, answers or requested changes, the count of rework rounds, the workflow version, the project and the requester), `WorkItemStatus`: `RECEIVED`, `IN_PROGRESS`, `BLOCKED`, `PAUSED`, `AWAITING_APPROVAL`, `DELIVERING`, `IN_REVIEW`, `DONE`, `CANCELLED`; its `inReview` flag and the `Kind` of a clarification (`ANSWER`, `REQUESTED_CHANGE`, `REVIEW`, `CHECKS`, `CONFLICT`)
- `IntentReceived` (with the `requester`, null in events from before it was named), `WorkItemActionTaken` (a person answered, retried, cancelled, paused or resumed, and it took effect; with their name), `StageRequested`, `DeliveryRequested`, `WorkItemCancelled`: domain events
- `ReviewRequested` (with the requester, null when a retry asks for the import again, the repository and the pull request)
- `RecentWork`: the work items of a workflow that ended last, for the comparison of a draft with recent work. It leaves out no project
- `WorkOutcomes`: how given work items ended, whether people accepted the change, and their rework rounds, by the definitions of the figures of delivery; for the figures of agent execution. It leaves out no project, so only those who see all may get what rests on it
- `ReleaseTraces`: why each of many work items was done (requirement, slice, criteria, iteration and the decisions about its scope, urgent reason, requester), for releases; it checks no access
- `TaskApi` with `TaskWork` and `TaskView`: the tasks of a plan, for the orchestrator: start a pass, report the outcome of a run or a merge, and get back what must be requested
- `PlanCreated` (the number of tasks), `TasksFinished`, `TasksBlocked` (with the reasons): their `runId` is the pass that the work item waits for, which is no run; that of `PlanCreated` is the run of the Planner
- `IterationApi`: the iteration of a project that runs or is in review, for project workflow, and the requirements that a proposal is about, for agent execution
- Events of planning, for the audit journal: `RequirementWritten`, `RequirementArranged`, `RequirementSplit`, `RequirementStarted`, `IterationPlanned`, `IterationStarted`, `IterationEnded`, `IterationClosed`, `ScopeSubmitted`, `ScopeDecided`. They hold numbers, digests and names, and nothing that people wrote
- `WorkItemView.requirement`: what the work item implements, null for work that people asked for by itself

## Rules

- `TaskApi` answers with everything that is outstanding, not only with what is new, so that a repeated step requests the same runs and merge again.
- Every `WorkItemApi` transition must stay idempotent: the orchestrator repeats steps.
- Every transition names the run that caused it: events arrive late, so it has no effect if the work item waits for another run.
- `awaitDelivery` answers whether delivery may start, as the others do. `revise` answers whether the run may be requested, and applies only in review; `merged` and `closed` need no run, as people decide them.
- `enterStage`, `rework`, `requestChanges` and `awaitApproval` answer whether the run may be requested; a repeated call gives the same answer.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-dbos`, `asf-work-management-adapter-api`, `asf-work-management-persistence`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).

## Work from issues

`IntentIntake` is how another context submits and answers for a user: access is checked behind it, in use cases. `WorkItemView.issue` is the issue that asked for the work and `question` the digest of the open question; both are null in results that an earlier release stored.
