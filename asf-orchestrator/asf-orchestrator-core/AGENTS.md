# asf-orchestrator-core

Plain Java interpreter of a compiled workflow.

## Contents

- Package `domain.model`: `Action`, `Trigger` (entities and value objects)
- `WorkflowInterpreter`: maps a `Trigger` to the next `Action`
- `ChooseActionQuery` and its handler: the way in; in the `application.<use case>` package
- `Trigger`: started, stage succeeded, stage failed
- `Action`: start stage, complete, block

## Rules

- Keep it pure: no I/O, no engine code, no state.
- A failed stage blocks the work item.

## Dependencies

- Uses: `asf-project-workflow-api`, `commons-core`
- Used by: `asf-orchestrator-dbos`

## Tests

`./mvnw test -pl asf-orchestrator/asf-orchestrator-core -am` (`WorkflowInterpreterTest`).
