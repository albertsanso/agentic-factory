# asf-change-delivery-rest-api

HTTP side of pull requests.

## Contents

- `PullRequestController`: `GET /work-items/{id}/pull-request` with the status, the latest head, the merge commit, when it was last checked and the feedback returned; 404 for work that was never delivered
- `ReviewController`: `GET /work-items/{id}/review`; 404 for a work item that reviews nothing

## Rules

- Reaches the domain only by pushing queries.
- The README shows the answer and `FirstSliceTest` compares its shape.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-change-delivery-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`).

## Builds

`BuildFailureController` (`GET /build-failures?repository=`, the same 404 for another project as for an unknown repository) and `DiagnosisController` (`GET /work-items/{id}/diagnosis`).
