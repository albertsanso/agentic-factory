# asf-tool-gateway-api

The catalogue of tools.

## Contents

- `ToolCatalogue`: the name of every tool and the names of its arguments

## Rules

- A tool or argument that is added, removed or renamed changes here and where the tool is implemented (`asf-tool-gateway-adapter-sandbox`); the tool gateway does not start when the two differ.
- A published agent definition keeps the names it was checked against. Removing or renaming a tool or argument leaves older versions naming something that no longer exists.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-core`, `asf-tool-gateway-runtime`

## Tests

No tests of its own. Covered by `ShippedToolsTest` (`asf-tool-gateway-runtime`) and `AgentCatalogueTest` (`asf-agent-execution-core`).
