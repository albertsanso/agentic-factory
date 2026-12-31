# asf-orchestrator-dbos

Durable workflows with DBOS, started by domain events.

## Contents

- `WorkflowStarter`: one workflow per event; the event ID is the workflow ID
- `AbandonedTransitions`: takes over, one pass at a time, the workflows of its own application version that have been open for longer than any transition takes: it counts the takeover in an attribute of the workflow and resumes it, which puts it in the queue that every replica polls. After the last allowed takeover it cancels the workflow. Those of other versions are only logged
- `FailedTransitions`: lists the workflows that ended in an error or were given up, whose transition nothing else repeats, and forks one again from its failed step, or from the start if no step failed
- `DeliveryWorkflow`: performs one transition (after reading the workflow of the work item in a step, for a success also the risk tier and the roles of the policy that `GateApi` assesses, and for defects the rework rounds), or cancels the runs and withdraws the gate and the change set of a cancelled work item, then ends. `gateDecided` moves on after an approval or returns with the comment. `delivered` puts the work item in review when a pull request is open (`inReview`), and completes it for an empty change. `feedbackReceived` revises or blocks it, `pullRequestMerged` finishes it and cancels its runs and gates, `pullRequestClosed` cancels it with the reason. After the last stage, `findDelivery` and then `awaitDelivery` or `complete`; `delivered` and `deliveryFailed` complete or block the work item once change delivery has answered. Delivery itself never runs here

## Rules

- Asks the interpreter through the query bus, and other contexts through their `api`.
- Only `AbandonedTransitions` cancels workflows, so `CANCELLED` means given up. The attribute names the workflow that it counts for, as a fork copies the attributes. DBOS sets its own count of recoveries to 0 at each resume.
- A workflow can be taken over while its first execution still runs, by the same process too. DBOS refuses every later checkpoint of the first one, so its step may have run and is not recorded: another reason why steps must be idempotent.
- A transition must end far within `asf.transitions.abandoned-after`, with all attempts of its steps.
- Never wait inside a workflow; the next event starts the next one.
- Each workflow runs in a short trace of its own that names the work item (`asf-platform-observability`). A span is not a step.
- Side effects go inside steps, and steps can repeat: every call must be idempotent. The event ID is also the new run ID, except for `StageRequested`, which names it.
- Read what a decision depends on in a step before the transition that changes it, so that a repeated workflow decides the same.
- When `GateApi` gives no decision after the attempts of its step (`NoDecisionException`), the work item is blocked with the reason and nothing follows; a retry runs the stage again. Every way to a next stage, a gate or a delivery after a run must go through `assess`. Only this exception means that: one of DBOS itself must reach DBOS.
- A gate opens in two steps, `awaitApproval` and then `open`, under the event ID; the work item is read again, and the gate withdrawn after a cancel in between.
- Request a run only if `enterStage`, `rework` or `requestChanges` allows it, and read the work item again afterwards: a cancel in between must still stop the run.
- When the steps of a workflow change, change `dbos.application.version` in `asf-control-plane-runtime`.
- `PullRequestImported` starts the first stage as `IntentReceived` does; `PostReview` awaits delivery whatever `delivers` says; `ReviewPosted` completes the work item. In a review the risk is assessed also after defects.

- `started` reads in a step whether the brief of a campaign stands for the specification (`WorkItemApi.brief`); the interpreter then starts the stage after the specifying one.
- `begin` starts the work of a stage: for one with `tasks`, `findTasks` and then `startTasks` while the plan has open tasks, else `requestRun`. A definition without tasks takes the same steps as before there were any: keep it so.
- `taskSucceeded`, `taskFailed`, `taskMerged` and `taskConflicted` record the outcome and request what `TaskWork` names in one step, `recordTask`. A repeat records nothing and requests the same IDs. The work item is read again at the end, also when nothing was requested.
- `WorkflowStarter` sends a run event with a `task` to these and never to those of a stage. `TasksFinished` and `TasksBlocked` start `stageSucceeded` and `stageFailed`, with the ID of the pass in place of a run.
- `requestRun` reads the latest specification (`StageResults`) inside its step. It is the approved one for every stage but the one that wrote it.

## Dependencies

- Uses: `asf-orchestrator-core`, `asf-project-workflow-api`, `asf-work-management-api`, `asf-agent-execution-api`, `asf-governance-api`, `asf-change-delivery-api`, `asf-platform-observability`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-orchestrator/asf-orchestrator-dbos -am` (`DeliveryWorkflowTest`, with a mocked `DBOS` that runs each step at once; `AbandonedTransitionsTest` and `FailedTransitionsTest`; `WorkflowSerializationTest`; `TransitionTracesTest`). Also covered by `FirstSliceTest` and `ReplicationTest`, with the real DBOS (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
