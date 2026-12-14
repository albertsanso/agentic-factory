# asf-project-workflow-api

Contract of the workflow definitions.

## Contents

- `CompiledWorkflow`: name, version and ordered `Stage`s (id, agent role, optional `Rework`: the earlier stage that defects lead back to, and the most rounds), ready to interpret
- `Workflows`: the version that new work starts with, and any published version by its `WorkflowRef`

## Rules

- A workflow needs at least one stage, each with its own ID; the stage list is immutable.
- `Rework` must name an earlier stage and allow at least one round.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-core`, `asf-orchestrator-dbos`, `asf-work-management-core`, `asf-project-workflow-adapter-api`

## Tests

`./mvnw test -pl asf-project-workflow/asf-project-workflow-api -am` (`CompiledWorkflowTest`). Also covered by `WorkflowInterpreterTest` (`asf-orchestrator-core`).
