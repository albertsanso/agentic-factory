# asf-execution-client

HTTP implementation of `SandboxApi`, used by the control plane and the tool gateway.

## Contents

- `HttpSandboxClient`

## Rules

- Transport only. Turns the status codes back into `SandboxException` reasons.

## Dependencies

- Uses: `asf-execution-api`
- Used by: `asf-control-plane-runtime`, `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
