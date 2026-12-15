# asf-orchestrator-core

Plain Java interpreter of a compiled workflow.

## Contents

- Package `domain.model`: `Action`, `Trigger`, `Clarification` (entities and value objects)
- `WorkflowInterpreter`: maps a `Trigger` to the next `Action` of one workflow, which `ChooseActionQuery` carries
- `ChooseActionQuery`, `ComposeInstructionsQuery` and their handlers: the way in; each pair in its own `application.<use case>` package
- `Trigger`: started, stage requested (by a person), stage succeeded (with the risk tier), stage failed, defects found (with the rework rounds used), gate decided (approved or not)
- `Action`: start stage, rework (return to an earlier stage), open gate (with the roles that the tier requires), return for changes, complete, block

## Rules

- Keep it pure: no I/O, no engine code, no state.
- A failed stage blocks the work item.
- Defects lead back to the stage that the definition names while rounds are left; otherwise they block the work item with the findings. The work item counts the rounds, not the interpreter.
- A succeeded stage opens its gate if the tier requires a role; otherwise, and once the gate is approved, what follows the stage happens. Requested changes lead to the stage that the gate names and count as no round.
- The instructions of a run are the description, followed by the clarifications, with the reason of the agent kept apart from the answer of the person, and a requested change introduced as what a reviewer asked for. Without clarifications they are the description.

## Dependencies

- Uses: `asf-project-workflow-api`, `commons-core`
- Used by: `asf-orchestrator-dbos`

## Tests

`./mvnw test -pl asf-orchestrator/asf-orchestrator-core -am` (`WorkflowInterpreterTest`, `ComposeInstructionsQueryHandlerTest`).
