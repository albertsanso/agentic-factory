# asf-project-workflow-adapter-api

Serves `Workflows` to other contexts in the same process.

## Contents

- `WorkflowsAdapter`: implements `Workflows`

## Rules

- Reaches the domain only by pushing queries; translates a `WorkflowDefinition` to a `CompiledWorkflow`.

## Dependencies

- Uses: `asf-project-workflow-api`, `asf-project-workflow-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `WorkflowVersionsIT` (`asf-e2e-tests`).
