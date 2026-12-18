# asf-knowledge-adapter-api

Serves `ArtifactStore` and `ArtifactTypes` to other contexts in the same process.

## Contents

- `ArtifactStoreAdapter`: implements `ArtifactStore`
- `ArtifactTypesAdapter`: implements `ArtifactTypes`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- `InvalidArtifactException` becomes `ArtifactRejectedException`; any other failed command becomes an exception, so the caller cannot miss it.
- No logic here, and no HTTP.

## Dependencies

- Uses: `asf-knowledge-api`, `asf-knowledge-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
