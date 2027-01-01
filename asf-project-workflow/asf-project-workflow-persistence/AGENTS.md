# asf-project-workflow-persistence

Implementation of `WorkflowDefinitionRepository` with JPA, and of `ProjectRepository` and `ProjectDraftRepository` with JDBC.

## Contents

- Package `workflowdefinition`: `WorkflowDefinitionRepositoryJpa`, the rows and their mappers
- `db/migration/project_workflow`: `V1` also inserts `simple@1.0.0` as it was built in, for work from before versions were recorded; `V2` adds the gates of stages
- `V4` adds `result`, `change` for versions from before; `V5` adds `feedback_to`, null for them
- Package `project`: `ProjectRepositoryJdbc`, projects with their repositories, members, approvers and approvals; appends the events of the aggregate to the outbox
- Package `projectdraft`: `ProjectDraftRepositoryJdbc`
- `V6` adds the tables of projects and drafts; `V7` adds `tasks_max_parallel` to stages, null for one without tasks
- `V8` adds the rules about iterations to definitions and their settings to projects, null for those from before

- `V9` adds `workflow_publication`, `workflow_draft` and the columns of a project's waiting version
- `V12` adds the setting of automatic merging to projects, both columns null where people merge everything
- Package `workflowpublication`: `WorkflowPublicationRepositoryJdbc`, and `WorkflowPublicationsJdbc`, which publishes and retires in one transaction with its events
- Package `workflowdraft`: `WorkflowDraftRepositoryJdbc`, the content as JSON

## Rules

- Owns the `project_workflow` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Rows of definitions are inserted once and never updated or deleted.
- The key of `project_repository` is the repository, so that two projects never have the same one. A refused `add` or `update` stores nothing, also no event.
- `update` names the revision that was read, and locks the row by it.
- Storing a new project removes its draft in the same transaction.

## Dependencies

- Uses: `asf-project-workflow-core`, `asf-project-workflow-api` (the events), `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest`, `WorkflowFilesTest`, `WorkflowPublicationTest` and `ProjectPersistenceTest` (`asf-control-plane-runtime`).
