# asf-work-management-rest-api

Public HTTP entry point of the factory.

## Contents

- `WorkItemController`: `POST /intents` (202 with `Location`), `GET /work-items/{id}`

## Rules

- Reaches the domain only by pushing commands and queries.
- `repository` is a name from the configuration of the execution service, never a URL.
- No authentication yet. `GET /work-items/{id}/changes` lives in `asf-agent-execution-rest-api`.

## Dependencies

- Uses: `asf-work-management-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
