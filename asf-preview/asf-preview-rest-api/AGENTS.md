# asf-preview-rest-api

HTTP side of previews.

## Contents

- `PreviewController`: `POST /work-items/{id}/preview` starts one (202; a live one is returned as it is), `DELETE` stops it, `GET` shows the latest (404 if there never was one). `POST .../preview/visits` answers with an address that opens it, only to a session of the portal (409 with an API token); all three roles may ask. A refusal and the limit answer 409 with the reason.

## Rules

- Below `/work-items/{id}`, so `ProjectSeparation` covers them. Start and stop: requesters and operators; read: auditors too (`SecurityConfiguration` of the control plane).
- Reaches the domain only by pushing commands and queries.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-platform-portal`, `asf-preview-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` and `SeparationTest` (`asf-control-plane-runtime`).
