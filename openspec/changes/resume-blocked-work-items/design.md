# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- Events are delivered at least once and unordered, and workflow steps can repeat after a crash. Today only `DONE` protects a work item from a late step, so a repeated `block` would block an item that was retried in the meantime.
- The run that a transition starts has the ID of the event that caused it. The outbox creates event IDs, so the aggregate does not know them.
- Earlier results are already safe. `RunRepository` takes outputs and changes only from runs that succeeded, and a blocked stage has none. A new run of that stage therefore starts from the changes of the earlier stages without further work.
- A run token works only while its run is `RUNNING`, and a worker that cannot renew its lease interrupts the agent. Ending the run is enough to stop both.
- `FinishRunCommandHandler` and `OpenWorkspaceCommand` already ignore a claim that has ended.

## Goals / Non-Goals

**Goals:**

- Every race between a person, a late event and a repeated step has one outcome, decided under the row lock of the work item.
- The contract between control plane, worker and tool gateway does not change.

**Non-Goals:**

- Telling a question apart from a failure. Both are a failed run with a reason; `loop-back-failed-verification` introduces the difference.
- Recording who acted. There is no identity before `authenticate-services`.
- Keeping the sandbox or the conversation of the blocked run. The new run starts over.

## Decisions

### A work item knows the run it waits for

`WorkItem` gets a `runId`. Each transition of `WorkItemApi` names the run whose outcome caused it, and has no effect if the item waits for another one:

- `enterStage(id, stage, runId, after)` accepts if the item waits for `after`, and then waits for `runId`. If it already waits for `runId`, nothing changes and the answer is the same as before.
- `complete(id, runId)` and `block(id, runId, reason)` accept only the awaited run.

`after` is null for the first stage. `RunCompleted` and `RunFailed` already carry the run ID; `WorkflowStarter` passes it on. A transition that is ignored is not an error, or DBOS would repeat the step.

Alternative: **check only the status.** After a retry the item is in progress again, so the old failure would look valid.

### Retry, answer and resume request a stage with one event

Each of them changes the item under its lock, gives it a new `runId`, and records `StageRequested(workItemId, stage, runId)`. The orchestrator starts that stage with exactly this run ID, through a new `Trigger.StageRequested(stage)`; the interpreter finds the agent role in the workflow definition. The second of two people finds the item in progress and is rejected.

Alternative: **one event per action** (`WorkItemRetried`, `WorkItemAnswered`, `WorkItemResumed`). The orchestrator would treat all three the same way.

### Pausing holds back the next stage, not the run

`PAUSED` is a status that `RECEIVED` and `IN_PROGRESS` can change to. While an item is paused:

- `enterStage` for a new run stores the stage as `dueStage` and answers that the run must not be requested. `DeliveryWorkflow` then ends.
- `complete` and `block` work as usual, so the item becomes `DONE` or `BLOCKED`.
- A run that the item already waits for may still be requested, as it counts as started.

Resuming with a `dueStage` requests that stage as above. Without one it only restores `RECEIVED` or `IN_PROGRESS`, because the outcome of the run in progress still follows.

Alternative: **a flag beside the status.** It would allow combinations such as paused and blocked, which the spec excludes.

### Cancelling ends the runs through an event

Cancelling sets `CANCELLED`, which no transition leaves, and records `WorkItemCancelled`. A workflow then calls `RunApi.cancel(workItemId)`, which sets every queued or running run to the new status `CANCELLED` and destroys the sandbox of its current attempt. A cancelled run publishes no event, as nobody needs one.

A cancel can fall between entering a stage and requesting its run. The `requestRun` step therefore reads the work item again **after** it requested the run, and cancels the runs if the item is cancelled. Whichever of the two comes last sees the other.

Cancelling a cancelled item again succeeds without effect, so a client can repeat a request whose answer was lost.

Alternative: **cancel the runs in the same transaction.** It would hold two contexts in one transaction, and fail when the execution process is down.

### Answers belong to the work item and travel in the instructions

A work item keeps its `Clarification`s (stage, question, answer) in the table `work_item_clarification`. The question is the blocked reason at the time of the answer. `WorkItemView` carries them, and the orchestrator appends them, oldest first, to the instructions of every run it requests. So later stages and later retries get them, and the text that an agent received stays stored with its run. The text is composed by plain code in `asf-orchestrator-core`. Without clarifications the instructions stay as they are today.

Alternative: **a field in `AgentTask`.** It changes the HTTP contract, the run table and the worker, and the agent would read the same text.

### HTTP

| Request | Allowed in |
| --- | --- |
| `POST /work-items/{id}/answer` with `{"answer": "..."}` | `BLOCKED` |
| `POST /work-items/{id}/retry` | `BLOCKED` |
| `POST /work-items/{id}/cancel` | all but `DONE` |
| `POST /work-items/{id}/pause` | `RECEIVED`, `IN_PROGRESS` |
| `POST /work-items/{id}/resume` | `PAUSED` |

Success answers 200 with the work item. An unknown item answers 404, an empty answer 400, and a state that does not allow the action 409 with a problem detail that names the state. The aggregate throws when an action is not allowed, so the update rolls back; the handler turns that into a `WorkItemRejection` value, as intake does with `IntentRejection`.

## Risks / Trade-offs

- [Until the event of a cancel is processed, about half a second, a worker can still claim a waiting run] → The spec allows it: the run is then stopped like a running one, and its result is ignored.
- [After a cancel, a worker notices only when it renews its lease, up to 20 seconds later, and may make a few more model calls] → Accepted. Its tools stop at once.
- [The execution process is down during a cancel] → The run is cancelled anyway, and the sandbox ends with its lifetime.
- [The question is text of an agent that read the repository, and reaches later agents as part of the task] → It is marked as the reason an agent gave, apart from the answer of the person. Agents already pass reports to each other.
- [Each answer makes the instructions longer] → Accepted: a person writes every one of them.
- [Retrying has no limit and each retry is billed] → A person decides each time; `add-run-budgets` adds limits.

## Migration Plan

- In `work_management`, `V3` adds `run_id` to `work_item`, `V4` creates `work_item_clarification` and `V5` adds `due_stage`: one migration per task group, so that each group can be merged on its own. `agent_execution` needs no migration, as its status is text.
- Items from before the migration have no `run_id`. Such an item accepts the outcome of any run until its next transition or action gives it one.
- The steps and arguments of the workflows change, so `dbos.application.version` becomes `"2"`. DBOS does not continue workflows of version 1 in version 2. One new version is enough if all task groups are released together; otherwise each released group that changes steps needs its own. Before the upgrade, let the old control plane run until `dbos.workflow_status` holds no unfinished workflow. They take well under a second, and waiting work items have none.
- Going back to the old version is possible only while no item is `PAUSED` or `CANCELLED` and no run is `CANCELLED`, because it does not know these values.
