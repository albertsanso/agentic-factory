# Proposal

## Why

Agents have four built-in tools. Other systems, such as issue trackers or documentation, cannot be offered to them without writing a tool in Java.

## What Changes

- Offer tools of configured external MCP servers through the tool gateway, under the same rules.

## Capabilities

### New Capabilities

- `external-tools`: offering tools of external MCP servers

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-tool-gateway-adapter-mcp`; `ToolGateway`.
- **Roadmap phase:** 2
- **Depends on:** `govern-tool-calls`
