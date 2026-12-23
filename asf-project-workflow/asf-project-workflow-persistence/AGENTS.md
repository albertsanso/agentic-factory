# asf-project-workflow-persistence

JPA implementation of `WorkflowDefinitionRepository`.

## Contents

- Package `workflowdefinition`: `WorkflowDefinitionRepositoryJpa`, the rows and their mappers
- `db/migration/project_workflow`: `V1` also inserts `simple@1.0.0` as it was built in, for work from before versions were recorded; `V2` adds the gates of stages
- `V4` adds `result`, `change` for versions from before; `V5` adds `feedback_to`, null for them

## Rules

- Owns the `project_workflow` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Rows are inserted once and never updated or deleted.

## Dependencies

- Uses: `asf-project-workflow-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest`, `WorkflowFilesTest` and `WorkflowPublicationTest` (`asf-control-plane-runtime`).
