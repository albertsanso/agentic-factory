# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- `WorkflowInterpreter` gets its one `CompiledWorkflow` in the constructor. `CompiledWorkflow` already checks where defects lead and the number of rounds, but not repeated stage IDs.
- `DeliveryWorkflow` makes its decision outside a step. That is safe only because the decision depends on nothing that is read there.
- An `api` module depends only on the kernel, so `WorkItemView` cannot use a type of `asf-project-workflow-api`.
- Agent roles are directories in `config/agents`. Today only the worker and the tool gateway read them. The worker does not start if a role has no `prompt.md`.
- Nothing in the code depends on the stage IDs `implement` and `test` or on the number of stages.
- `edit-workflow-definitions` has decided that the control plane stores published versions and that the files remain the source of what ships with the factory.

## Goals / Non-Goals

**Goals:**

- One immutable definition per version, found by name and version for as long as the database exists.
- The interpreter stays a pure function.
- Mistakes show up when the process starts, not when a work item reaches the stage.

**Non-Goals:**

- The rest of the target structure of project workflow: projects, templates and the event `WorkflowDefinitionPublished`, which nothing would consume yet.

## Decisions

### One file per version

```yaml
# config/workflows/simple-1.0.0.yaml
workflow: simple
version: 1.0.0
stages:
  - id: implement
    agent: coder
  - id: test
    agent: tester
    rework:
      stage: implement
      max-rounds: 3
```

`workflow`, `version`, `id` and `agent` are the keys of the overview's example. Its `max_review_rounds` belongs to the stage that is repeated; here `rework` stays with the stage that finds the defects, as in `CompiledWorkflow`, because that also says where they lead. Keys have hyphens, as in `model-prices.yaml`.

Every `*.yaml` in the directory is read. The file name is a convention; the content counts. Names and stage IDs are lower-case words with hyphens; versions are three numbers. A key that is not listed here is an error.

Alternative: **one file per workflow, changed in place, with Git as its history.** Fewer files, but the control plane would see only the latest content, and a changed version number is easy to forget. With stored versions that mistake is caught in both layouts; with one file per version, going back is removing a file.

### Published versions are stored in the control plane

A new schema `project_workflow` holds `workflow_definition` (name, version, time of publication) and `workflow_stage` (position, ID, role, and where defects lead). Rows are inserted once and never updated or deleted.

This is what makes two requirements hold: a published version cannot get other content, and running work survives the removal of its file. Contents are compared after parsing, so comments and formatting do not matter.

`V1` of the schema also inserts `simple@1.0.0` as it was built in. Work items from before the upgrade therefore have their version even if an installation changes or removes the shipped file before its first start.

Alternatives:

- **Only files.** No new schema and one module fewer, but a changed or removed file would break running work unnoticed.
- **A copy of the definition in each work item.** Running work would be safe, but a reused version could not be detected, and work management would hold data that is not its own.

### Check everything first, then publish, then accept work

1. `WorkflowFiles` in the runtime reads the YAML, as `ToolPolicyFiles` and `ModelPriceFiles` do in theirs. It rejects unknown keys and passes on what it found together with the file name.
2. `WorkflowCatalogue` in `asf-project-workflow-core` checks all of it against the known roles, and picks the current version: the highest one of the workflow in `ASF_WORKFLOW` (`simple`). It is a bean, so an error ends the start.
3. `PublishWorkflowsCommand` stores the new versions in one transaction, or fails if a stored one differs. It runs once all beans exist and before the web server, the outbox relay and DBOS start, so no work item can name a version that is not stored.

The roles are the directories in `ASF_AGENTS_DIR` that contain a `prompt.md`. The control plane reads only their names.

Alternative: **skip an invalid definition and start with the rest.** New work would then silently use an older version than the operator expects. Not starting is also what missing prices and wrong budgets lead to.

### The current version comes from the files, not from the database

Only versions whose file is present are candidates for new work. Removing the newest file and restarting returns to the version before it, while work that already runs on the newest one finishes with it.

Alternative: **the highest stored version.** A bad version could then be replaced only by a higher one.

### The work item is pinned when the intent is accepted

`SubmitIntentCommandHandler` asks a new interface `Workflows` in `asf-project-workflow-api` for the current version and passes it to `WorkItem.createNew`. `Workflows` has two methods, `current()` and `find(ref)`; `WorkflowsAdapter` in the new `asf-project-workflow-adapter-api` implements it through the query bus and translates to `CompiledWorkflow`.

`WorkflowRef(name, version)`, written as `simple@1.0.0`, goes into the kernel: work management and project workflow both need it in their `api`.

The version is set once and there is no method to change it. Migration `V7` of `work_management` adds `workflow_name` and `workflow_version`. Existing rows get `simple` and `1.0.0`. The columns keep these defaults, so that the previous release can still insert work items after going back.

Alternative: **pin when the first stage starts.** The overview says "in force when it started", and the two moments are normally less than a second apart. But until then the work item would have no version, and each reader would have to handle that.

### The definition is read in a step

Each transition of `DeliveryWorkflow` begins with a new step, `findWorkflow`, which reads the version of the work item and returns the `CompiledWorkflow`. A short database failure is then retried as in any other step, and a repeated workflow decides on the recorded definition. `ChooseActionQuery` carries the workflow next to the trigger, so `asf-orchestrator-core` needs no repository and stays free of I/O. `cancelled` needs no definition and stays as it is.

DBOS stores the result of a step as JSON with class names. A test must show that `CompiledWorkflow` with its nested records and a missing `rework` survives this.

The new step changes `dbos.application.version` to `"3"`.

Alternative: **read it outside a step.** The version would stay `"2"`, since a pinned definition never changes. But a database failure at that moment would end the workflow as failed, and the work item would wait for ever.

## Risks / Trade-offs

- [A mistake in a definition keeps the control plane down after a restart] → Intended; the message names file and stage. Running work waits and continues after the correction.
- [Work that runs on a bad version cannot be moved to a corrected one] → Cancel it and submit the intent again. Its changes can be fetched before.
- [A role is removed from `config/agents` while running work still needs it] → A file that names the role stops the start. If that file is gone too, the run fails, and the work item is blocked with the reason until the role is back.
- [The worker or the tool gateway does not know a new role yet] → They read roles when they start. The README says to restart them before the control plane.
- [Two control planes start at the same time with a new version] → One of them fails on the primary key and starts normally the second time.
- [A workflow with many stages costs more] → The budgets apply per work item, whatever the workflow.
- [Three more modules] → `adapter-api` is the one the target structure does not list, but the access rule requires it: contexts in the same process reach project workflow through its `api`.

## Migration Plan

- Deploy `config/workflows` with the control plane. From another working directory, set `ASF_WORKFLOWS_DIR` and `ASF_AGENTS_DIR`.
- Let the old control plane run until no DBOS workflow is open, as the README describes, then replace it. Agent workers and gateways stay.
- Running work items continue with `simple@1.0.0`, which does what the built-in workflow did.
- Going back: wait again until no workflow is open. It works only while every unfinished work item is on `simple@1.0.0`, because the old release runs its built-in workflow for all of them. It ignores the new schema and columns.
