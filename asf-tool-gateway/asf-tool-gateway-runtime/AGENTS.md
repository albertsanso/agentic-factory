# asf-tool-gateway-runtime

Spring Boot process, port 8082.

## Contents

- `ToolGatewayApplication`: wiring of buses, MCP servlet, tools and HTTP clients
- `ToolPolicyFiles`: reads `<role>/tools.yaml`

## Rules

- `TracedTool` adds the span of each tool call: name and sizes, never content.
- Health is on `ASF_MANAGEMENT_PORT` (9082) without a token; ready while the control plane and the execution process answer.
- It signs its calls with the private key in `ASF_SERVICE_KEY_FILE` (`.asf/keys/tool-gateway.key`) and does not start without it. Its own callers are checked by the run token only, so it has no Spring Security.
- Policies are read at startup. A role without `tools.yaml` gets no tools.
- No database: run data comes from the control plane.

## Dependencies

- Uses: `asf-tool-gateway-mcp-server`, `asf-tool-gateway-adapter-sandbox`, `asf-agent-execution-client`, `asf-execution-client`, `asf-platform-security`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-runtime -am` (`IdentityTest`: no start without its key); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).
