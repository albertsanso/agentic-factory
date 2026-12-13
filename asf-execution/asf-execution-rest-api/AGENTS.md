# asf-execution-rest-api

HTTP side of `SandboxApi`.

## Contents

- `SandboxController`: `/sandboxes`

## Rules

- `REJECTED` answers 422, `LOST` 410, `UNAVAILABLE` 503. Keep `asf-execution-client` in step.

## Dependencies

- Uses: `asf-execution-api`
- Used by: `asf-execution-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
