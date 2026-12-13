# asf-orchestrator-core

Plain Java interpreter of a compiled workflow.

## Contents

- Package `domain.model`: `Action`, `Trigger`, `Clarification` (entities and value objects)
- `WorkflowInterpreter`: maps a `Trigger` to the next `Action`
- `ChooseActionQuery`, `ComposeInstructionsQuery` and their handlers: the way in; each pair in its own `application.<use case>` package
- `Trigger`: started, stage requested (by a person), stage succeeded, stage failed
- `Action`: start stage, complete, block

## Rules

- Keep it pure: no I/O, no engine code, no state.
- A failed stage blocks the work item.
- The instructions of a run are the description, followed by the clarifications, with the reason of the agent kept apart from the answer of the person. Without clarifications they are the description.

## Dependencies

- Uses: `asf-project-workflow-api`, `commons-core`
- Used by: `asf-orchestrator-dbos`

## Tests

`./mvnw test -pl asf-orchestrator/asf-orchestrator-core -am` (`WorkflowInterpreterTest`, `ComposeInstructionsQueryHandlerTest`).
