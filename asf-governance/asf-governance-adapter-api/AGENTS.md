# asf-governance-adapter-api

Serves `GateApi`, `GateRecords`, `WorkHistory` and others to other contexts in the same process.

## Contents

- `GateApiAdapter`: implements `GateApi`
- `GateDecisionsAdapter`: implements `GateDecisions`; asks `CheckGateAccessQuery` before it pushes a decision, and answers as for no gate without access
- `GateRecordsAdapter`: implements `GateRecords`
- `WorkHistoryAdapter`: implements `WorkHistory`
- `RiskTiersAdapter`: implements `RiskTiers`
- `ActivePolicyAdapter`: implements `ActivePolicy`

- `AutomaticMergesAdapter`, `MergeSamplesAdapter`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A failed command becomes an exception, so the caller cannot miss it.
- No logic here, and no HTTP.

## Dependencies

- Uses: `asf-governance-api`, `asf-governance-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

`GateDecisionsAdapterTest`. Otherwise covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
