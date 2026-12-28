# asf-preview-persistence

Stores previews in the schema `preview`.

## Contents

- `persistence.preview`: `PreviewJPA` with `GenerationJPA`, and `PreviewRepositoryJpa`, which also claims previews for the sweep and keeps the requests of the proxies (`egress_request`)

- `persistence.visit`: `VisitRepositoryJdbc`

## Rules

- A partial unique index allows one live preview of a work item. The limit is counted under one advisory lock.
- `claim` takes a preview that is live or has a sandbox to remove, with `for update skip locked`.
- Writes publish the events of the aggregate to the outbox in the same transaction.

## Dependencies

- Uses: `asf-preview-api`, `asf-preview-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`).
