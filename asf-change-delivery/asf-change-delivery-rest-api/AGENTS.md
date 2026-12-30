# asf-change-delivery-rest-api

HTTP side of pull requests and releases.

## Contents

- `PullRequestController`: `GET /work-items/{id}/pull-request` with the status, the latest head, the merge commit, when it was last checked and the feedback returned; 404 for work that was never delivered
- `ReviewController`: `GET /work-items/{id}/review`; 404 for a work item that reviews nothing
- `ReleaseController`: `/projects/{key}/releases` (list, prepare, read one, change, read again, cancel) and `GET /work-items/{id}/release`

## Rules

- Reaches the domain only by pushing commands and queries, and `WorkItemApi` for the project of a work item.
- "Not found" of a release is a `ProblemDetail` and no `ResponseStatusException`: its body must have no timestamp, so that a hidden project answers like an unknown one.
- The README shows the answer and `FirstSliceTest` compares its shape.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-change-delivery-core`, `asf-work-management-api`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`).

## Builds

`BuildFailureController` (`GET /build-failures?repository=`, the same 404 for another project as for an unknown repository) and `DiagnosisController` (`GET /work-items/{id}/diagnosis`).
