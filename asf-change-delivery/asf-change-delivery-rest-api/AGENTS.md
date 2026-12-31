# asf-change-delivery-rest-api

`ReleaseController` also takes statements, submits, takes back, approves and refuses releases, and answers `GET /release-approvals`. `POST .../tags` (operators) tries missing tags again, and `POST .../deployments` takes a report of a pipeline. Every work item ID in an answer is a plain UUID. `GET /work-items/{id}/release` answers for every work item that the caller sees, with `releasing` false for a project without releases. It redeems the signature of an approval; a core never sees a password. It streams an audit pack as a ZIP one file at a time, uncompressed and with a fixed time, so that downloads are identical.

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
