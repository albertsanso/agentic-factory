# asf-project-workflow-adapter-api

Serves `Workflows` and `Projects` to other contexts in the same process.

## Contents

- `WorkflowsAdapter`: implements `Workflows`
- `ProjectsAdapter`: implements `Projects`

## Rules

- Reaches the domain only by pushing queries; translates a `WorkflowDefinition` to a `CompiledWorkflow`.

## Dependencies

- Uses: `asf-project-workflow-api`, `asf-project-workflow-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `WorkflowVersionsIT` and `ProjectsIT` (`asf-e2e-tests`).
