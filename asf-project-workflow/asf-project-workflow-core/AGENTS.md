# asf-project-workflow-core

Workflow definitions: what makes one valid, and which versions are published.

## Contents

- Package `domain.model`: `WorkflowDefinition`, `Stage`, `Rework`, `Gate`, `Exit`, `WorkKind` (the kinds of work, each with its setting and the result it needs) (values); `Exit` is validated: known checks and severity, a percentage, and a rework stage
- `WorkflowCatalogue`: checks what the files declare (`DeclaredWorkflow`) against the known roles, and picks the current version; `InvalidWorkflowException` names file and stage
- `PublishWorkflowsCommand`, `FindCurrentWorkflowQuery`, `FindWorkflowQuery` and their handlers, each pair in its own `application.<use case>` package
- `WorkflowDefinitionRepository`: outbound port, in package `domain.port`

## Rules

- A published version never changes: publishing other content under it fails, and then nothing of that call is stored.
- Two definitions are the same if their content is, whatever their files look like.
- New work follows the highest version by number among the files, not among the stored ones.
- A setting that is not supported must be refused, never ignored.
- Does not depend on `asf-project-workflow-api`; the adapter translates.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- A definition has a `result` (`change`, the default, or `review`). A review has no `rework`, `exit` or `gate`, and no agent that keeps its changes. The catalogue picks the current workflow of each `WorkKind` (only that of intents must have a file) and refuses one with the wrong result. That of requests for tests must require the check `test-only` in a stage and have no agent that keeps its changes after it.

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`
- Used by: `asf-project-workflow-adapter-api`, `asf-project-workflow-persistence`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-project-workflow/asf-project-workflow-core -am` (`WorkflowCatalogueTest`, `PublishWorkflowsCommandHandlerTest`, `FindWorkflowQueryHandlerTest`).
