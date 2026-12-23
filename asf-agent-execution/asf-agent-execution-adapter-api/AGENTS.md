# asf-agent-execution-adapter-api

Serves `RunApi`, `RunCosts`, `RunModels` and `StageResults` to other contexts in the same process.

## Contents

- `RunApiAdapter`: implements `RunApi`
- `RunCostsAdapter`: implements `RunCosts`
- `RunModelsAdapter`: implements `RunModels`
- `StageResultsAdapter`: implements `StageResults`
- `AgentReleasesAdapter`: implements `AgentReleases`, for quality

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A failed command becomes an exception, so the caller cannot miss it.
- No logic here, and no HTTP: callers in another process use a `client` module.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-agent-execution-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
