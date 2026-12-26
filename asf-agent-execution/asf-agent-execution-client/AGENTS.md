# asf-agent-execution-client

HTTP implementation of `RunQueue`, `RunAccess`, `ToolCallLedger`, `ContextPackLedger` and `UsageLedger` for other processes.

## Contents

- `HttpRunQueue`: used by the agent worker
- `HttpRunAccess`: used by the tool gateway; it sets the token on the grant it receives, reads the starting change from a raw body and its headers (an empty patch is a change; 204 is none), and 409 on it is `RunNotHeldException`; `startingMerge` splits a body of two patches by `X-Ancestor-Length`
- `HttpToolCallLedger`: used by the tool gateway; it throws whenever the call is not recorded
- `HttpContextPackLedger`: used by the tool gateway; 409 means `false`
- `HttpUsageLedger`: used by the LLM gateway
- `HttpExternalToolRegistry`: used by the tool gateway; a definition that is not there is empty

## Rules

- Transport only. Mirrors the controllers in `asf-agent-execution-rest-api`; 409 means `false`, and for `UsageLedger` 404 does.

## Dependencies

- Uses: `asf-agent-execution-api`
- Used by: `asf-agent-worker-runtime`, `asf-control-plane-runtime` (test), `asf-llm-gateway-runtime`, `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
