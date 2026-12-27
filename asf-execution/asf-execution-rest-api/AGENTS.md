# asf-execution-rest-api

HTTP side of `SandboxApi`.

## Contents

- `SandboxController`: `/sandboxes`; a patch is a raw `application/octet-stream` body, never JSON: `PUT /sandboxes/{run}/{attempt}?repository=` creates or replaces a sandbox (with `X-Base-Commit` and `X-Three-Way` it starts from the body; a body without `X-Base-Commit` is 400), and `GET .../changes` answers with the patch and `X-Base-Commit`, or 204 if the sandbox is gone; `PUT .../merge?repository=&ours=&ancestor=` does the same and merges a change into the start: its body is the start, the ancestor and the change to merge, one after the other, with the lengths of the first two in the query; `GET .../conflicts` lists the files in conflict; `POST .../egress` takes the proxy records (a POST because each is returned once); `PUT ...?purpose=PREVIEW&port=&lifetime=` creates a sandbox for a preview, `POST .../application` starts its application, and `POST .../requests` passes one request: request and answer are each the length of a JSON head in four bytes, the head and the raw body, and the answer is written as it arrives
- `RepositoryController`: `GET /repositories`, names only

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- `REJECTED` answers 422, `LOST` 410, `UNAVAILABLE` 503. Keep `asf-execution-client` in step.

## Dependencies

- Uses: `asf-execution-api`, `asf-execution-core`, `commons-core`
- Used by: `asf-execution-runtime`

## Tests

No tests of its own. Covered by `SandboxChangesOverHttpTest`, `ApplicationOverHttpTest` (`asf-execution-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
