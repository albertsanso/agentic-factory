# asf-tool-gateway-core

Tool registry, role policy and call logging.

## Contents

- Package `domain.model`: `ToolDefinition`, `ToolPolicy`, `ToolResult` (entities and value objects)
- `CallToolCommand`, `ListToolsQuery`, `MayUseToolQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `ToolGateway`: checks, calls and logs; used only by the handlers
- `Tool`: outbound port, in package `domain.port`
- `ToolDefinition`, `ToolResult`
- `ToolPolicy`: allow-list of tools per role

## Rules

- A new handler must be registered in `ToolGatewayApplication`.
- A role may use only listed tools; a policy that names an unknown tool fails at startup.
- Return `ToolResult.error` for mistakes the agent can correct. Throw only when the run cannot continue.

## Dependencies

- Uses: `asf-agent-execution-api`, `commons-core`
- Used by: `asf-tool-gateway-adapter-sandbox`, `asf-tool-gateway-mcp-server`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-core -am` (`ToolGatewayTest`).
