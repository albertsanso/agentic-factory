# asf-agent-execution-client

HTTP implementation of `RunQueue`, `RunAccess`, `ToolCallLedger` and `UsageLedger` for other processes.

## Contents

- `HttpRunQueue`: used by the agent worker
- `HttpRunAccess`: used by the tool gateway; it sets the token on the grant it receives, and 409 on the starting change is `RunNotHeldException`
- `HttpToolCallLedger`: used by the tool gateway; it throws whenever the call is not recorded
- `HttpUsageLedger`: used by the LLM gateway

## Rules

- Transport only. Mirrors the controllers in `asf-agent-execution-rest-api`; 409 means `false`, and for `UsageLedger` 404 does.

## Dependencies

- Uses: `asf-agent-execution-api`
- Used by: `asf-agent-worker-runtime`, `asf-control-plane-runtime` (test), `asf-llm-gateway-runtime`, `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
