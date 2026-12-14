# Proposal

## Why

The workflow `simple@1.0.0` is hard-coded in `OrchestratorConfiguration`, so changing stages needs a release. Work items do not record which version they started with, so a changed workflow would also apply to running work.

## What Changes

- Read workflow definitions from `config/workflows/`, one file per version. The hard-coded workflow becomes the file `simple-1.0.0.yaml`, with the same stages and limit.
- Validate and compile them when the control plane starts. It does not start with an invalid definition, and says which file and stage is wrong.
- Store each version when it is first seen. A stored version never changes, and stays available to running work after its file is gone.
- Start new work items with the highest version of one workflow, `simple` unless configured otherwise.
- Pin each work item to the version it started with, and show that version over HTTP.

Not included:

- Choosing a workflow per intent, repository or project. That is `set-up-projects`.
- Gates, exit criteria and several agents per stage. They come with `add-risk-gates` and `add-review-agents`. Until then a definition that uses them is rejected, not silently run without them.
- Inheritance between definitions (`extends`). It comes with the templates in `set-up-projects`.
- Publishing without a restart, and drafts. That is `edit-workflow-definitions`.
- Moving running work to another version.

## Capabilities

### New Capabilities

- `workflow-definitions`: declaring, validating and versioning workflows

### Modified Capabilities

None. `rework-loop` already takes the stage to return to and the number of rounds from the workflow definition.

## Impact

- **Affected:** `OrchestratorConfiguration`, `BusConfiguration`, `ContextConfiguration` and `PlatformConfiguration`; `CompiledWorkflow`; `ChooseActionQuery` and `DeliveryWorkflow`; `WorkItem`, `WorkItemView` and the answer of `GET /work-items/{id}`, which gets the field `workflow`; README.
- **New modules:** `asf-project-workflow-core`, `-persistence` and `-adapter-api`, and the database schema `project_workflow`.
- **Configuration:** the control plane now needs `config/workflows` and `config/agents` when it starts.
- **Upgrade:** the steps of a workflow change, so `dbos.application.version` becomes 3 and open workflows must finish first.
- **Not affected:** agent workers and gateways.
- **Roadmap phase:** 1
- **Depends on:** nothing
