# asf-knowledge-persistence

PostgreSQL implementation of `ArtifactRepository`, `ArtifactContent` and `ArtifactTypeRepository`.

## Contents

- Package `artifact`: `ArtifactRepositoryJpa`, `ArtifactJPA`, its mapper and helper; `ArtifactContentJdbc` keeps the bytes in `artifact_content`
- Package `artifacttype`: `ArtifactTypeRepositoryJpa`, `ArtifactTypeJPA` and its helper

## Rules

- Owns the `knowledge` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `add` inserts the artifact (a conflict on its id or on its version returns false), then its content and its event, in one transaction.
- Rows are inserted by native queries and never updated. `seq` orders them, so "in the order written" never depends on clocks.
- Content has no foreign key, so that phase 2 can move it to object storage under the same keys.
- Events are appended in the same transaction as the state change.

## Dependencies

- Uses: `asf-knowledge-api`, `asf-knowledge-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

`ArtifactRepositoryIT` against PostgreSQL (needs Docker or Podman). Also covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
