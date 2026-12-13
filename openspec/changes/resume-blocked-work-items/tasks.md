# Tasks

## 1. Late events cannot undo an action

- [x] 1.1 Give `WorkItem` the `runId` it waits for, let `enterStage`, `complete` and `block` ignore the outcome of any other run, add the migration `V3` with `run_id` and the mapping, and verify with unit tests in `WorkItemTest`: an old outcome changes nothing, a repeated transition gives the same answer, and an item without `runId` accepts any run
- [x] 1.2 Pass the run IDs through `WorkItemApi`, its adapter and commands, `WorkflowStarter` and `DeliveryWorkflow`, set `dbos.application.version` to `"2"`, describe the upgrade in the README, update the `AGENTS.md` of the changed modules, and verify that the existing cases of `FirstSliceTest` pass

## 2. Retry and answer

- [x] 2.1 Add `WorkItem.retry`, the event `StageRequested` with its translation in the persistence module, the command and its handler, and `WorkItemRejection`, and verify with unit tests: a retry gets a new run ID, and a retry in every other state is rejected and changes nothing
- [x] 2.2 Add `Trigger.StageRequested`, its workflow that uses the run ID of the event, and the `Subscription`, and verify with `WorkflowInterpreterTest` that it starts the named stage with its agent role
- [x] 2.3 Add `POST /work-items/{id}/retry` with the answers 404 and 409, and verify in `FirstSliceTest`: a retry of the `test` stage claims a new run of that stage with the report of the Coder, a second retry answers 409 naming the state, and a repeated `block` for the old run leaves the item in progress
- [x] 2.4 Add `Clarification`, the migration `V4` with the table `work_item_clarification`, `WorkItem.answer`, its command and `POST /work-items/{id}/answer`, and verify with unit tests that the question is the blocked reason and that an empty answer is rejected and leaves the item blocked
- [x] 2.5 Append the clarifications to the instructions with plain code in `asf-orchestrator-core`, and verify with a unit test that instructions without clarifications stay unchanged, and in `FirstSliceTest` that the answer reaches the same stage, a retry after another failure, and the next stage
- [x] 2.6 Document retry and answer in the README and the `AGENTS.md` of the changed modules, and verify that the `curl` commands work as written

## 3. Cancel

- [x] 3.1 Add `RunStatus.CANCELLED`, `Run.cancel`, and `RunApi.cancel` with its command and handler that destroys the sandbox of the current attempt, and verify with unit tests: queued and running runs end without an event, ended runs stay as they are, a late result is ignored, and a failing sandbox removal does not fail the command
- [x] 3.2 Add `WorkItem.cancel`, the event `WorkItemCancelled` with its translation, workflow and `Subscription`, the check after requesting a run, and `POST /work-items/{id}/cancel`, and verify with unit tests that no transition leaves `CANCELLED`, that `DONE` cannot be cancelled and that cancelling twice records one event
- [x] 3.3 Verify in `FirstSliceTest` that after a cancel during a run its token and lease end and its result changes nothing, that a waiting run is withdrawn, and that an item cancelled after a stage succeeded starts no further run; verify the cancel between entering a stage and requesting its run with a unit test of `DeliveryWorkflow`, the first in `asf-orchestrator-dbos`, which needs the test dependencies and a stand-in for `DBOS` that runs each step at once
- [x] 3.4 Add a case to `DeliveryIT` that cancels while the agent works, and verify that the sandbox disappears and the agent makes no further model call after the worker has lost its lease
- [x] 3.5 Document cancelling and its delay in the README and the `AGENTS.md` of the changed modules, and verify that the `curl` command works as written

## 4. Pause and resume

- [x] 4.1 Add the status `PAUSED`, `dueStage` with the migration `V5`, `WorkItem.pause` and `WorkItem.resume`, let `enterStage` answer whether the run may be requested, and verify with unit tests: a due stage is kept and requested once on resuming, resuming without one requests nothing, failure and completion work during a pause, and pausing a blocked, done or cancelled item is rejected
- [x] 4.2 Let `DeliveryWorkflow` end when the stage is held back, add `POST /work-items/{id}/pause` and `/resume`, and verify in `FirstSliceTest`: no run can be claimed after the paused stage succeeds, resuming continues with the next stage and the kept changes, and resuming before the run ends starts no second run
- [x] 4.3 Document pausing in the README and the `AGENTS.md` of the changed modules, remove "A blocked work item stays blocked" from `docs/requirements/project-structure-and-modules.md`, correct the rows on blocked and paused work in `docs/requirements/portal-screens.md`, and verify that no document still says that blocked work cannot continue

## 5. Final check

- [x] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
