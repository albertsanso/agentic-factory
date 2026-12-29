# asf-tool-gateway

The only way an agent can act: an MCP server that offers tools, checked against the agent version of the run, limited, run at most once per call ID, recorded, and with their output marked as untrusted. It also builds the context pack that a run starts with.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-tool-gateway-api](asf-tool-gateway-api/AGENTS.md) | The catalogue of tools and their arguments; the settings and names of external tools. |
| [asf-tool-gateway-core](asf-tool-gateway-core/AGENTS.md) | Tool registry, the policy of a run, and the way of each call through the ledger. |
| [asf-tool-gateway-mcp-server](asf-tool-gateway-mcp-server/AGENTS.md) | MCP over HTTP at `/mcp`; takes the place of a `rest-api` module. |
| [asf-tool-gateway-adapter-sandbox](asf-tool-gateway-adapter-sandbox/AGENTS.md) | The file and command tools, run inside the sandbox of the run. |
| [asf-tool-gateway-adapter-mcp](asf-tool-gateway-adapter-mcp/AGENTS.md) | The MCP client of the external tool servers. |
| [asf-tool-gateway-runtime](asf-tool-gateway-runtime/AGENTS.md) | Spring Boot process, port 8082. |

## How it fits together

The grant of a run names the change set it starts from and holds none of it; `Workspace` fetches the content once, when the first tool call opens the sandbox.

Request path: MCP request with a run token → `McpEndpoint` → `ToolGateway` (tools and argument rules of the run's grant, `ToolCallLedger.admit`) → `SandboxTools` → execution service → `ToolCallLedger.finish`. The requests that left the sandbox through its egress proxy while a tool ran (`CommandResult.egress`) travel in the `ToolResult` to the report of that call; the agent never sees them.

Context pack: MCP prompt `context-pack` (argument `task`) → `McpEndpoint` → `BuildContextPackCommand` → `RunSources` (`SandboxRunSources`, on the Git objects of `HEAD`) → `ContextSelection` and `ContextPacker` → `ContextPackLedger` → the pack. It is no tool: it is in no allow-list and counts as no call.

External tools: `ExternalServersConfiguration` reads `config/tool-servers.yaml` and the credentials and looks at each server on a timer → `ExternalToolWatch` → `ExternalServers` (`McpExternalServers`) → the report goes to the control plane (`ExternalToolRegistry`). A call: grant → `ToolGateway` (offered, size, rules, the digest that the server shows, all before `admit`) → `McpExternalServers` → `finish`. `McpEndpoint` registers external tools from the grant of each request.

**A control plane that is lost while it answers** costs no attempt if another one is there: the check of the run token and the admission of a call with an ID are asked again, up to three times. An admission whose answer was lost comes back as `UNKNOWN`: nobody knows what became of the call, so the gateway does not run the tool and tells the agent that the outcome is unknown, and the agent goes on. Without any answer the request fails as before.

The gateway is stateless: the state of tool calls is in the control plane (`asf-agent-execution`), which also publishes `ToolInvoked`. So it has no `-persistence` module; its `-api` holds the names of the tools and the settings of the external servers. What it keeps about external servers is what the last look showed and the approved definitions.
