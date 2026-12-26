# asf-tool-gateway-api

The catalogue of tools, and what names external ones.

## Contents

- `ToolCatalogue`: the name of every built-in tool and the names of its arguments
- `ExternalToolName`: joins and splits `<server>__<tool>`; `isExternal` errs on the side of true, as what goes to such a tool leaves the factory
- `ToolServers` and `ToolServer`: `config/tool-servers.yaml`, parsed and checked here for the control plane and the tool gateway alike

## Rules

- A tool or argument that is added, removed or renamed changes here and where the tool is implemented (`asf-tool-gateway-adapter-sandbox`); the tool gateway does not start when the two differ.
- A published agent definition keeps the names it was checked against. Removing or renaming a tool or argument leaves older versions naming something that no longer exists.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-core`, `asf-llm-gateway-core`, `asf-control-plane-runtime`, `asf-tool-gateway-runtime`

## Tests

`ExternalToolNameTest` and `ToolServersTest`. The catalogue is covered by `ShippedToolsTest` (`asf-tool-gateway-runtime`) and `AgentCatalogueTest` (`asf-agent-execution-core`).
