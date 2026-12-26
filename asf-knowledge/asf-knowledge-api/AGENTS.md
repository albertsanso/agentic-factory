# asf-knowledge-api

Contract of the artifact store.

## Contents

- `ArtifactStore`: stores an artifact (validated, as the next version of its work item, stage and type) and reads them back; `ofRun` lists those that name a run and `records` those of a work item, both without content
- `ArtifactTypes`: the published versions of types, with their schemas
- `NewArtifact`, `ArtifactRecord`, `StoredArtifact`, `ArtifactType`: what goes in and what comes out; `ArtifactRecord` holds no content
- `ArtifactRejectedException`: the type is unknown or the content breaks its schema
- `ArtifactStored`: the event, once per stored artifact; nothing subscribes to it yet

## Rules

- The caller chooses the id of a `NewArtifact`; storing it again stores nothing and answers with the first.
- `attributes` carry small facts that readers need without the content (a change set names its `baseCommit` and `threeWay`).
- `ArtifactStored` is stored in the outbox by its simple class name, so renaming it strands pending events.
- Only contracts: no logic and no domain types.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-knowledge-persistence`, `asf-knowledge-adapter-api`, `asf-agent-execution-core`, `asf-agent-execution-adapter-api`

## Tests

No tests of its own.
