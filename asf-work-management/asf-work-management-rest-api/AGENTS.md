# asf-work-management-rest-api

Public HTTP entry point of the factory.

## Contents

- `WorkItemController`: `POST /intents` (202 with `Location`), `GET /work-items/{id}`, `GET /repositories`, and `POST /work-items/{id}/answer`, `/retry`, `/cancel`, `/pause`, `/resume` (200, 404, 409 with the status; 400 for an empty answer)

## Rules

- Reaches the domain only by pushing commands and queries.
- `repository` is a name from the configuration of the execution service, never a URL. An unknown one answers 400, and 503 when the names cannot be asked for.
- No authentication yet. `GET /work-items/{id}/changes` lives in `asf-agent-execution-rest-api`.

## Dependencies

- Uses: `asf-work-management-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
