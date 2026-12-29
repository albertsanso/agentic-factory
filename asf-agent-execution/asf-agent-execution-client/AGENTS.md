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
- What only reads (the grant of a token, the starting change and merge) and the admission of a tool call that has an ID are repeated (`RepeatedCall`) when the control plane was lost while it answered. The ledger admits an ID once: if the first request was admitted and its answer lost, the second gets `UNKNOWN`, and the tool does not run. An admission without an ID and `openWorkspace` are never repeated.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-platform-security`
- Used by: `asf-agent-worker-runtime`, `asf-control-plane-runtime` (test), `asf-llm-gateway-runtime`, `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `LostReplicaTest` (`asf-tool-gateway-runtime`), `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
