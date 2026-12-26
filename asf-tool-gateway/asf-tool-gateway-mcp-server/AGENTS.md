# asf-tool-gateway-mcp-server

MCP over HTTP at `/mcp`; takes the place of a `rest-api` module.

## Contents

- `McpEndpoint`: the servlet and the authentication filter; also serves the prompt `context-pack`, with no messages for a run without a pack

## Rules

- Tools run on the thread of the request (`immediateExecution`), which holds its trace.
- `_meta["asf/call-id"]` of a `tools/call` request is the ID by which a repeat of the call is known; without it a call is never replayed.
- An exception of a call becomes a JSON-RPC error, which the worker reads as the tools being down.
- Reaches the domain only by pushing commands and queries.
- External tools are registered from the grant of each request, before the SDK sees it. One that is withheld from a run is registered with an empty schema only if nothing is, so that a call gets a denial and not a protocol error, also after a restart. Exchanging a definition leaves a moment without the tool, so each request holds a read lock until the SDK has found what it asks for (`RunPolicyTest` fails without the lock).
- Stateless: every request carries the run token and is checked, so an ended run loses its tools at once.
- Arguments are validated against the tool schema, and a run sees only the tools of its grant.

## Dependencies

- Uses: `asf-tool-gateway-core`, `commons-core`
- Used by: `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `UnadmittedCallTest` (`asf-tool-gateway-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
