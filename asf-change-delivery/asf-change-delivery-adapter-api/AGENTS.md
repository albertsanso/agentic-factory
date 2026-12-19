# asf-change-delivery-adapter-api

Serves `ChangeDeliveryApi` to other contexts in the same process.

## Contents

- `ChangeDeliveryApiAdapter`: implements `ChangeDeliveryApi`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- No logic here, and no HTTP.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-change-delivery-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`).
