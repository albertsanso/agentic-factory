# asf-project-workflow-api

Contract of the workflow definitions.

## Contents

- `CompiledWorkflow`: name, version and ordered `Stage`s (id, agent role), ready to interpret

## Rules

- A workflow needs at least one stage; the stage list is immutable.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-core`

## Tests

No tests of its own. Covered by `WorkflowInterpreterTest` (`asf-orchestrator-core`).
