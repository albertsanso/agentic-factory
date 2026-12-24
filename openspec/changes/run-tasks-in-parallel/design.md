# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `WorkItem` waits for exactly one `runId`. The outcome of any other run is ignored, which is what makes late events harmless.
- A change set is the whole difference from the base commit, not what one run added. Every reader (policy, checks, gates, delivery, the patch download, the next sandbox) takes the latest `change-set` of the work item.
- Two such patches with a common start cannot be applied one after the other: the common part would clash with itself.
- Without a change set, a sandbox starts from the current head of the repository. Two runs that start at different moments can get different commits.
- `RunCompleted`, `RunFailed` and `DefectsFound` name the stage. A workflow is started per event and performs one transition; nothing waits in it.
- Sandboxes run the image of the repository, so its Git can be old. Git on content of an agent runs only inside a sandbox.
- A worker process performs 4 runs at a time (`ASF_WORKER_CONCURRENCY`), and the queue is first come, first served over all work items.

## Goals / Non-Goals

**Goals:**

- One line of changes per work item stays, so that no reader of changes learns about tasks.
- Work on existing workflows takes the same steps as before, so `dbos.application.version` stays.
- Merging costs no model call unless there is a conflict, and no sandbox if nothing else was merged in between.

**Non-Goals:**

- Approving, editing or changing a plan. A retry of the planning stage writes another one, but only before tasks start.
- Answering one task while others run.
- Other stages in parallel, such as review and security.
- A fair queue between work items. The limit per work item is what protects the others.

## Decisions

### 1. The shipped process

```yaml
workflow: planned
version: 1.0.0
feedback-to: implement
stages:
  - id: specify          # as in simple 2.0.0, with the gate of the requester
    agent: analyst
  - id: plan
    agent: planner
  - id: implement
    agent: coder
    tasks:
      max-parallel: 3
  # test, review and security as in simple 2.0.0
```

```
specify --> plan --> implement ------------------------> test --> review --> security --> PR
                      |  T1 --+                           |                               |
                      |  T2 --+--> T4   (merge each)      |                               |
                      |  T3 -----------                   |                               |
                      +<-- one Coder, combined change <---+---------- defects, feedback --+
```

A stage with `tasks` has two ways to run. If the plan has open tasks, it runs those. Once all are merged, it is an ordinary stage with one agent on the combined change, which is what rework, requested changes and feedback need.

It is a workflow of its own because planning adds a run to every intent, and most intents do not need one. `ASF_WORKFLOW=planned` makes it the default of an installation.

*Alternative:* `simple@3.0.0`. New work takes the highest version, so an upgrade would change cost and process for everybody.

*Alternative:* a second stage only for rework. Stages run in order, so it would also run when there is nothing to rework.

### 2. The plan is an artifact, its progress an aggregate

`plan@1.0.0` in `config/artifact-types`: `summary`, and `tasks` with `id`, `title`, `description`, `dependsOn`, `criteria` and `areas` (the paths it expects to touch). What the schema cannot express is checked where the rules of a specification are, in `FinishRunCommandHandler`: the requirement *Invalid plans are refused*. An agent that produces a plan must have `changes: discard` and a context pack, checked at startup.

`TaskPlan` is a new aggregate of work management, which the target structure already names as the owner of plans. It is created from the artifact when the stage with tasks first starts, and holds each task with its state, its current run and the reason of a block:

```
            deps merged,                  run
            slot free                  succeeded              merged
 WAITING ---------------> RUNNING ---------------> MERGING ----------> DONE
    ^                     |  ^                      |    |
    |            run failed  | resolve conflict     |    | merge cannot run
    |                     v  +----------------------+    v
    +---- resume ------ BLOCKED <------------------------+
```

A blocked merge remembers that, and `resume` returns it to `MERGING`. The aggregate decides what may start; the row lock on the plan puts the outcomes of tasks that end together in order.

*Alternative:* tasks inside `WorkItem`. It has 700 lines of rules about one run, and every one would need a second meaning.

*Alternative:* child work items. They would bring intents, gates, budgets and pull requests of their own, all to be suppressed.

### 3. The work item waits for the stage, the plan for the runs

`enterStage` gives the work item a run ID, as always. For a stage with open tasks no run gets that ID; it names this pass through the stage. Tasks have run IDs that the plan chooses and stores when it starts them, so a repeated step requests the same runs, which has no effect.

When the last task is merged, the plan records `TasksFinished` with the ID of the pass; when nothing runs or can start and a task is blocked, `TasksBlocked` with the reasons. From there on the work item sees one stage that succeeded or failed, and policy, pause, cancel and late events work as they do today.

Run events, `AgentTask` and `Run` get an optional `task`. `WorkflowStarter` sends events with one to new workflows:

| Event | Workflow | What it does |
| --- | --- | --- |
| `RunCompleted` with a task | `taskSucceeded` | task to `MERGING`, request the next merge |
| `RunFailed`, `DefectsFound` with a task | `taskFailed` | block the task, start what is ready |
| `TaskMerged` | `taskMerged` | task to `DONE`, start what is ready, request the next merge |
| `TaskMergeConflict` | `taskConflicted` | start the run that resolves it |
| `TaskMergeFailed` | `taskFailed` | block the task |
| `TasksFinished` | `stageSucceeded` | as for a run |
| `TasksBlocked` | `stageFailed` | as for a run |

`perform` gets a branch for `StartStage`, `Rework`, `Revise` and `ReturnForChanges`: a stage with `tasks` and open tasks starts those instead of a run. No definition in use has such a stage, so workflows that are open during an upgrade repeat with the same steps.

### 4. Starting points are pinned

A run of a task stores what it starts from: a change set by ID, or only a commit. All its attempts use it, and the merge uses it as the common ancestor. Other runs keep starting from the latest change set.

The first tasks have no change set to start from. The run that writes the plan therefore reads the base commit of its sandbox, and stores it with the plan, although its changes are discarded. `plan` and every task then see the same commit, whatever happens to the default branch.

### 5. Task changes have a type of their own

The change of a task is stored as `task-change-set@1.0.0`, under the stage name `implement/T1`. A `change-set` under `implement` is written only by a merge. So `changes()` keeps its meaning without a change in any reader, and a half-finished parallel change can never reach a gate.

Reports of tasks are stored under `implement/T1` too. IDs of stages cannot contain a slash, so there is no clash, and "the latest report of each stage" gives later stages and gates one report per task. A task run gets the reports of the stages before it but none of other tasks: these may speak of code that is not in its sandbox.

### 6. Merging

Agent execution owns changes, so it owns merges: `RunApi.requestMerge`, a table `task_merge` with a lease, and a `MergeSweep` that works outside any workflow, as `VerificationSweep` does. The plan requests one merge at a time per work item.

| Case | What happens |
| --- | --- |
| Nothing was merged since the task started | Its change becomes the combined change. No sandbox |
| Otherwise | Three-way merge in a fresh sandbox: ancestor is the pinned start, ours the combined change, theirs the change of the task |
| Merge is clean | The collected result is the new combined change |
| Merge conflicts | `TaskMergeConflict` |
| Sandbox unavailable | Tried again; after the attempts, `TaskMergeFailed` |

The execution service gets an optional `merge` in `SandboxSpec` with ancestor and theirs. It builds a commit for each of the three states, checks out ours and runs `git cherry-pick --no-commit` of theirs, then points `HEAD` back at the base commit, so that collecting changes works as ever. A trial with Git 2.53 covered cumulative patches, a deleted file, a binary file and CRLF: clean merges keep every byte, conflicts leave markers, and unmerged files are listed in the index.

*Alternative:* `git merge-tree --write-tree --merge-base`. It needs Git 2.40 in the image of every repository.

*Alternative:* merging all tasks at the end. Dependent tasks need the merged state anyway, and conflicts would pile up in one place.

*Alternative:* `git apply --3way`, as after a conflict with the base branch. The common part of two cumulative patches conflicts with itself.

### 7. Conflicts are resolved by the agent of the stage

The conflict becomes another run of the same task, by the agent of the stage. Its sandbox starts from the same merge, with the markers in the files, and its instructions name both tasks and say to keep the intent of both. Its pinned start is the combined change, and no other merge starts before it is done. So its own result is merged by the first row of the table, and a conflict cannot repeat.

A modification against a deletion leaves no markers. So the instructions also list the files in conflict, taken from the index. `FinishRunCommandHandler` fails such a run if a file from that list still has conflict markers in its added lines.

*Alternative:* an agent role for merging. The Coder already resolves conflicts with the base branch, and another role is another prompt to maintain and evaluate.

### 8. Blocking, pausing and resuming

- **Block.** Tasks that do not depend on the blocked one go on. The work item is blocked when nothing runs, merges or can start. The one reason lists all blocked tasks. An answer goes to every later run, as today.
- **Resume.** `StageRequested` enters the stage with a new ID for the pass; the plan takes it over and starts the blocked tasks from the current combined change.
- **Pause.** Before the plan starts a task it asks the work item, in the same transaction. A paused one remembers the stage as due, so that `resume` records `StageRequested`, as it does for a stage that became due.
- **Cancel.** `runs.cancel` already stops every run of a work item; it also withdraws the merges. The work item is read again after each request, as for single runs.

### 9. What an agent is told

`ComposeInstructionsQuery` gets the task: its full text, the text of its criteria, and the titles of the others marked *already in your sandbox*, *being done by others now* or *comes later*. Plan text is fenced, as an agent wrote it. For runs without a task the instructions do not change by a byte.

`planner@1.0.0` has `read_file` and `run_command`. Its prompt says: prefer few tasks; one task is a good plan for small work; split where files do not overlap; put shared interfaces in an early task that others depend on; each task leaves the build green and brings its tests.

### 10. Rules of definitions

Whether a stage plans follows from what its agent produces, as for specifications. The rules in *Stages with tasks are validated* are checked at startup where those for the Analyst are. Because nothing returns to the plan or before it once tasks have started, a work item has at most one `TaskPlan`.

A gate or exit criteria on the planning stage are refused too: there is no change yet, and a gate would show an empty one.

### 11. Budgets

No new kind of budget. The check before each call already adds up the cost of all runs of a work item, so parallel runs share its budget and overshoot by at most one call each. During an outage the gateway knows what was left per run only, so parallel runs can each spend it; the run budget limits that. The defaults (40 USD per work item, 6 per run) are tight for many tasks, so the README says to raise the first for projects that choose `planned`.

### 12. Reading it

`GET /work-items/{id}/tasks` in `asf-work-management-rest-api`: the tasks with state, dependencies, criteria, reason and run IDs. `GET /work-items/{id}/usage` gets the task of each run. The work item page of the portal gets a section for tasks. `latestChange` in `WorkItem.tsx` must ignore the changes of single tasks, or it loads the combined change too often and names the wrong run.

The journal gets `PlanCreated` with the number of tasks, and `task` in the entries about runs. The provenance lists the plan and groups runs by task.

## Risks / Trade-offs

- [Parallel tasks cost more: each reads the code anew] → Opt-in workflow, a prompt that prefers few tasks, and cost per run is visible.
- [Two changes merge cleanly but do not work together] → The Tester and the checks see only the combined change, and defects go to one Coder with all of it.
- [One work item takes most of the workers] → `max-parallel`, 3 as shipped with 4 slots per worker. The README says to add workers.
- [More sandboxes at the same time] → At most `max-parallel` and one merge per work item. The README names the memory needed.
- [A question waits until the other tasks end] → The portal shows the blocked task at once. Answering single tasks can follow if this hurts.
- [A bad plan is found only in the tasks] → Defects return to a Coder that has the whole change. If the plan itself is wrong, the work is cancelled and submitted again.
- [A run ID without a run surprises a reader] → Policy and gates look up by work item. A test follows the ID of a pass through assessment, gate and provenance.

## Migration Plan

1. Update the execution service first, then the tool gateway, then the control plane: each accepts what the older ones send. Agent workers need no change.
2. The first start of the control plane adds the tables and columns, and publishes `plan`, `task-change-set`, `planner@1.0.0`, which is released as the first of its role, and `planned@1.0.0`.
3. Choose `planned@1.0.0` for a project, and raise its budget per work item.

To go back, let projects choose another workflow, and let work on `planned` end or cancel it. Then remove the workflow file, the Planner and the two types, and deploy the old release. The new tables and columns can stay.
