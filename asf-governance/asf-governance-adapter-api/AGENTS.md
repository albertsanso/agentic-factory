# asf-governance-adapter-api

Serves `GateApi`, `GateRecords`, `WorkHistory` and others to other contexts in the same process.

## Contents

- `GateApiAdapter`: implements `GateApi`
- `GateRecordsAdapter`: implements `GateRecords`
- `WorkHistoryAdapter`: implements `WorkHistory`
- `RiskTiersAdapter`: implements `RiskTiers`
- `ActivePolicyAdapter`: implements `ActivePolicy`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A failed command becomes an exception, so the caller cannot miss it.
- No logic here, and no HTTP.

## Dependencies

- Uses: `asf-governance-api`, `asf-governance-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
