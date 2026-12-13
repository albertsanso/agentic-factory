# asf-tool-gateway-core

Tool registry, role policy and call logging.

## Contents

- `ToolGateway`: the single entry to all tools
- `Tool`, `ToolDefinition`, `ToolResult`
- `ToolPolicy`: allow-list of tools per role

## Rules

- A role may use only listed tools; a policy that names an unknown tool fails at startup.
- Return `ToolResult.error` for mistakes the agent can correct. Throw only when the run cannot continue.

## Dependencies

- Uses: `asf-agent-execution-api`
- Used by: `asf-tool-gateway-adapter-sandbox`, `asf-tool-gateway-mcp-server`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-core -am` (`ToolGatewayTest`).
