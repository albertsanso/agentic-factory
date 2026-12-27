# asf-preview-rest-api

HTTP side of previews.

## Contents

- `PreviewController`: `POST /work-items/{id}/preview` starts one (202; a live one is returned as it is), `DELETE` stops it, `GET` shows the latest (404 if there never was one). A refusal and the limit answer 409 with the reason.

## Rules

- Below `/work-items/{id}`, so `ProjectSeparation` covers them. Start and stop: requesters and operators; read: auditors too (`SecurityConfiguration` of the control plane).
- Reaches the domain only by pushing commands and queries.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-preview-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` and `SeparationTest` (`asf-control-plane-runtime`).
