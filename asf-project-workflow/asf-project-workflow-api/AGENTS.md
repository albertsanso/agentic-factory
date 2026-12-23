# asf-project-workflow-api

Contract of the workflow definitions.

## Contents

- `CompiledWorkflow`: name, version and ordered `Stage`s (id, agent role, optional `Rework`: the earlier stage that defects lead back to, and the most rounds; optional `Gate`: the stage that requested changes return to, and the lowest risk tier at which each approver role is required), ready to interpret
- `Workflows`: the version that new work starts with, and any published version by its `WorkflowRef`
- `CompiledWorkflow.feedbackStage()`: where feedback of the pull request returns, the first stage if the definition names none
- `CompiledWorkflow.Result`; `Workflows.current(WorkKind)`, empty if that kind of work has no workflow

## Rules

- A stage with `Exit` criteria (checks, `fail-on`, minimum coverage) needs `Rework`.
- A workflow needs at least one stage, each with its own ID; the stage list is immutable.
- `Rework` must name an earlier stage and allow at least one round.
- `Gate` names its own stage or an earlier one and at least one approver role.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-core`, `asf-orchestrator-dbos`, `asf-work-management-core`, `asf-project-workflow-adapter-api`

## Tests

`./mvnw test -pl asf-project-workflow/asf-project-workflow-api -am` (`CompiledWorkflowTest`). Also covered by `WorkflowInterpreterTest` (`asf-orchestrator-core`).
