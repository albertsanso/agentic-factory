# asf-agent-worker-adapter-mcp

MCP client of the tool gateway.

## Contents

- `McpToolbox`: implements `Toolbox` with the run token

## Rules

- Uses plain MCP and must not depend on tool gateway modules.
- An unknown tool is an error output for the agent; a gateway failure is a `ToolsUnavailableException`.

## Dependencies

- Uses: `asf-agent-worker-core`
- Used by: `asf-agent-worker-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
