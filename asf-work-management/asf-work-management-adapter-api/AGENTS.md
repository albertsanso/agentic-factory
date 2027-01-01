# asf-work-management-adapter-api

Serves `WorkItemApi` and `TaskApi` to other contexts in the same process.

## Contents

- `WorkItemApiAdapter`: implements `WorkItemApi`
- `TaskApiAdapter`: implements `TaskApi`
- `IterationApiAdapter`: implements `IterationApi`
- `WorkOutcomesAdapter`: implements `WorkOutcomes`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A failed command becomes an exception, so the caller cannot miss it.
- No logic here, and no HTTP: callers in another process use a `client` module.

## Dependencies

- Uses: `asf-work-management-api`, `asf-work-management-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).

`IntentIntakeAdapter` serves `IntentIntake`.
