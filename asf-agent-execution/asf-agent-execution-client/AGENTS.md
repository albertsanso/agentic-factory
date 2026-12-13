# asf-agent-execution-client

HTTP implementation of `RunQueue` and `RunAccess` for other processes.

## Contents

- `HttpRunQueue`: used by the agent worker
- `HttpRunAccess`: used by the tool gateway

## Rules

- Transport only. Mirrors the controllers in `asf-agent-execution-rest-api`; 409 means `false`.

## Dependencies

- Uses: `asf-agent-execution-api`
- Used by: `asf-agent-worker-runtime`, `asf-control-plane-runtime` (test), `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
