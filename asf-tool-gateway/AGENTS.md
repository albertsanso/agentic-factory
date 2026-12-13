# asf-tool-gateway

The only way an agent can act: an MCP server that offers tools, checked against the role of the run.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-tool-gateway-core](asf-tool-gateway-core/AGENTS.md) | Tool registry, role policy and call logging. |
| [asf-tool-gateway-mcp-server](asf-tool-gateway-mcp-server/AGENTS.md) | MCP over HTTP at `/mcp`; takes the place of a `rest-api` module. |
| [asf-tool-gateway-adapter-sandbox](asf-tool-gateway-adapter-sandbox/AGENTS.md) | The file and command tools, run inside the sandbox of the run. |
| [asf-tool-gateway-runtime](asf-tool-gateway-runtime/AGENTS.md) | Spring Boot process, port 8082. |

## How it fits together

Request path: MCP request with a run token → `McpEndpoint` → `ToolGateway` (role check) → `SandboxTools` → execution service.

Planned but not present yet: `-api`, `-persistence`, `adapter-mcp`; rate limits, idempotency keys and audit events.
