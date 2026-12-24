# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `./mvnw verify` green and can be merged alone: nothing changes for new work until group 7 ships `planned@1.0.0`, and then only for those who choose it.

## 1. Merging in a sandbox

- [ ] 1.1 Add the optional `merge` (ancestor and theirs) to `SandboxSpec`, its HTTP form and `SandboxService`. Verify in `SandboxServiceTest` and, with real containers, in `SandboxIT`:
  - changes to different lines of one file, a deleted, a binary and a CRLF file come out byte for byte;
  - the collected result is the difference from the base commit, and a sandbox can start from it;
  - without `merge` the calls to Git are the same as before.
- [ ] 1.2 Report the files in conflict to the caller. Verify for the same lines, for a modification against a deletion and for two new files of the same name, and that a patch that does not fit its base commit is refused and not reported as a conflict.

## 2. Plans

- [ ] 2.1 Add `plan@1.0.0` and the rules that its schema cannot express. Verify in `FinishRunCommandHandlerTest` that no tasks, 13 tasks, a repeated ID, an unknown dependency, a circle and a criterion left out each fail the run with a reason that names it, and store nothing.
- [ ] 2.2 Store the base commit of the sandbox with the plan and add `StageResults.plan`. Verify that files that the Planner wrote are not kept, and that a plan from a run that never opened its sandbox is refused.
- [ ] 2.3 Require `changes: discard` and a context pack of agents that produce a plan. Verify in startup tests that a violation names the file.

## 3. Runs of tasks

- [ ] 3.1 Add `task` and the pinned start to `AgentTask`, `Run` and its table, and `task` to the run events. Verify that events and rows of an older release are read, and that a second attempt starts from the same state although another change was merged in between.
- [ ] 3.2 Store what such a run produces as `task-change-set` and as a report under `<stage>/<task>`, and leave the reports of other tasks out of its claim. Verify that `changes`, the patch download, the policy and the checks do not see the change of a task, and that later stages get one report per task.
- [ ] 3.3 Serve a merge as the starting point of a run, through `RunAccess` and the tool gateway. Verify in a test of `Workspace` that the sandbox is created with it, and that a grant still holds no content.

## 4. Merges

- [ ] 4.1 Add `requestMerge`, its table with a lease, `MergeSweep` and the events `TaskMerged`, `TaskMergeConflict` and `TaskMergeFailed`. Verify each row of the table in the design, that a repeated request merges once, that a task without changes merges cleanly, that a sweep that stops in between is taken over, and that no sandbox is left behind.
- [ ] 4.2 Fail a run that resolves a conflict and leaves markers in a file in conflict. Verify also that markers in other files, such as documentation about Git, fail nothing.
- [ ] 4.3 Withdraw merges on `cancel`. Verify that a merge that ends after the cancel stores no combined change.

## 5. Progress of a plan

- [ ] 5.1 Add the aggregate `TaskPlan`, its tables, commands and the events `PlanCreated`, `TasksFinished` and `TasksBlocked`. Verify in `TaskPlanTest`:
  - order of dependencies, the limit, and one merge at a time;
  - independent tasks go on after a block, and the block is recorded once with all reasons;
  - a resume runs blocked tasks only, and a blocked merge without its task;
  - a repeated or late outcome changes nothing.
- [ ] 5.2 Hold back tasks of a paused or cancelled work item. Verify in tests with a real database that a pause and the merge of a dependency at the same time neither lose nor start the task, and that `resume` starts it once.
- [ ] 5.3 Add `GET /work-items/{id}/tasks` with its access rule. Verify in `FirstSliceTest` and `SeparationTest` each state, an empty list for work without a plan, and 404 for those without access to the project.

## 6. Orchestration

- [ ] 6.1 Add `tasks` with `max-parallel` to the definition, its file, its table and `CompiledWorkflow`, and the startup rules of the design. Verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest` that each violation names file and stage, and that published definitions are unchanged.
- [ ] 6.2 Add the workflows for tasks and the branch of `perform`. Verify in `DeliveryWorkflowTest`:
  - for definitions without tasks, the names and order of the steps are the same as before;
  - each workflow of the design can be repeated from any step without a second run or merge;
  - after all tasks are merged, rework, requested changes and feedback start one run;
  - a cancel between the request of two tasks stops both.
- [ ] 6.3 Add the task to `ComposeInstructionsQuery`, and the text for a conflict. Verify that text that looks like the end of a fence stays inside, and that instructions without a task are the same byte for byte.
- [ ] 6.4 Record `PlanCreated` and the task of each run in the journal and the provenance. Verify that no text of a plan is in the journal, and that the ID of a pass gets an assessment and a gate and is not shown as a run.

## 7. Portal and shipped workflow

- [ ] 7.1 Show the tasks on the page of a work item, and base `latestChange` on the combined change only. Verify every state, a blocked task while others run, a failed request, keyboard and narrow screen with `scripts/verify.sh portal`.
- [ ] 7.2 Write `config/agents/planner/1.0.0` and `config/workflows/planned-1.0.0.yaml`, with its description for the project setup. Verify in `AgentFilesTest`, `AgentPublicationTest` and `WorkflowFilesTest` that both are published, and that new work without a choice still follows `simple`.
- [ ] 7.3 Teach `FakeClaude` the Planner, and add `TasksIT` with real sandboxes and the fake GitHub. Verify:
  - two independent tasks overlap in time, and a third that depends on both has their changes;
  - a conflict is resolved by an agent, and the Tester gets the combined change;
  - one of three tasks is blocked, answered, and the other two do not run again;
  - a defect and a failed check start one Coder run and neither the Planner nor a task;
  - one pull request holds everything, from the planned commit although the default branch moved.
- [ ] 7.4 Extend `RecoveryIT`: kill the control plane while tasks run and while a merge runs. Verify that every task is merged exactly once. Extend `UpgradeIT`: verify that work on `simple@2.0.0` finishes with unchanged steps.
- [ ] 7.5 Describe planning in the README: when to choose it, limits, workers, memory and budgets, answering blocked tasks, the upgrade and going back. Update the root `AGENTS.md`, "First slice" in `docs/requirements/project-structure-and-modules.md` and the row *Tasks* in `docs/requirements/portal-screens.md`. Verify that `ReadmeChecksTest` passes.

## 8. Final check

- [ ] 8.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 8.2 **(owner)** Submit one small and one larger intent on `planned` for a real repository with real Claude, which is billed. Verify that the small one gets one task and the larger one a sensible split, and note cost and duration next to those of `simple` in the README.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
