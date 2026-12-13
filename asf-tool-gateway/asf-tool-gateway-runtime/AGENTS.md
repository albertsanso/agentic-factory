# asf-tool-gateway-runtime

Spring Boot process, port 8082.

## Contents

- `ToolGatewayApplication`: wiring of buses, MCP servlet, tools and HTTP clients
- `ToolPolicyFiles`: reads `<role>/tools.yaml`

## Rules

- Policies are read at startup. A role without `tools.yaml` gets no tools.
- No database: run data comes from the control plane.

## Dependencies

- Uses: `asf-tool-gateway-mcp-server`, `asf-tool-gateway-adapter-sandbox`, `asf-agent-execution-client`, `asf-execution-client`
- Used by: `asf-e2e-tests` (test)

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
