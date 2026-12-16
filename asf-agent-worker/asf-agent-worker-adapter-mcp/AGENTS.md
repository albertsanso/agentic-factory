# asf-agent-worker-adapter-mcp

MCP client of the tool gateway.

## Contents

- `McpToolbox`: implements `Toolbox` with the run token

## Rules

- Sends the trace context of the calling thread with each request.
- Uses plain MCP and must not depend on tool gateway modules.
- Sends the ID that the model gave a call as `_meta["asf/call-id"]`, so that the gateway runs a repeated call only once.
- An unknown tool is an error output for the agent; a gateway failure is a `ToolsUnavailableException`.

## Dependencies

- Uses: `asf-agent-worker-core`
- Used by: `asf-agent-worker-runtime`

## Tests

`McpToolboxTest` (the trace context and the call ID). The rest is covered by `DeliveryIT` (`asf-e2e-tests`).
