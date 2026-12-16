# asf-tool-gateway-mcp-server

MCP over HTTP at `/mcp`; takes the place of a `rest-api` module.

## Contents

- `McpEndpoint`: the servlet and the authentication filter

## Rules

- Tools run on the thread of the request (`immediateExecution`), which holds its trace.
- Reaches the domain only by pushing commands and queries.
- Stateless: every request carries the run token and is checked, so an ended run loses its tools at once.
- Arguments are validated against the tool schema, and a role sees only its own tools.

## Dependencies

- Uses: `asf-tool-gateway-core`, `commons-core`
- Used by: `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
