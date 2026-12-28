# asf-execution-client

HTTP implementation of `SandboxApi`, used by the control plane and the tool gateway.

## Contents

- `HttpSandboxClient`

## Rules

- Transport only. Turns the status codes back into `SandboxException` reasons.
- A merge has a path of its own (`/merge`), so that an execution process that does not know it refuses the request and never starts a sandbox without it.
- The answer of `request` is left open and read as it is consumed; one that breaks off fails the read.
- A patch is a raw body. Whether there is one is told by the status and `X-Base-Commit`, never by an empty body. Requests for bytes also accept `application/problem+json`, so that the reason of a refusal arrives.

## Dependencies

- Uses: `asf-execution-api`
- Used by: `asf-control-plane-runtime`, `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `SandboxChangesOverHttpTest`, `ApplicationOverHttpTest` (`asf-execution-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
