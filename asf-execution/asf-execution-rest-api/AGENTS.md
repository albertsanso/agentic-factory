# asf-execution-rest-api

HTTP side of `SandboxApi`.

## Contents

- `SandboxController`: `/sandboxes`; `POST .../egress` takes the proxy records (a POST because each is returned once)
- `RepositoryController`: `GET /repositories`, names only

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- `REJECTED` answers 422, `LOST` 410, `UNAVAILABLE` 503. Keep `asf-execution-client` in step.

## Dependencies

- Uses: `asf-execution-api`, `asf-execution-core`, `commons-core`
- Used by: `asf-execution-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
