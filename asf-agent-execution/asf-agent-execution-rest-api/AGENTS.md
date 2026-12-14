# asf-agent-execution-rest-api

HTTP side of the run interfaces, plus the patch download.

## Contents

- `RunController`: `/runs/claim`, lease, `succeeded`, `failed`, `defects-found`
- `RunAccessController`: `POST /run-grants`, workspace
- `ChangesController`: `GET /work-items/{id}/changes` with `X-Base-Commit`
- `Contract`: translates answers to the types in `api`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A lost claim answers 409, nothing to do answers 204.
- Tokens travel in the request body, never in the URL.
- Change these paths together with `asf-agent-execution-client`.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-agent-execution-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
