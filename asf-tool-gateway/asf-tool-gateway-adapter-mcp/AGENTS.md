# asf-tool-gateway-adapter-mcp

The MCP client of the external tool servers.

## Contents

- `McpExternalServers`: implements `ExternalServers` over Streamable HTTP, one client for each server, made on first use

## Rules

- A server is sent the name and arguments of a call and its own credential: no trace headers, no `_meta`, no ID of the run. No capabilities are declared, so that a server can ask nothing. No redirect is followed.
- The credential is replaced in everything that comes back, errors and descriptions included, before anything logs or returns it.
- An answer above 2 MB is an error, and more than 30,000 bytes of text are cut in the middle. A call never throws.
- A lost session is opened again once and the call repeated, which is safe only because the tools read.

## Dependencies

- Uses: `asf-tool-gateway-core`, `asf-platform-kernel`, the MCP SDK
- Used by: `asf-tool-gateway-runtime`; its test jar (`FakeMcpServer`) also by the tests of the runtime and `asf-e2e-tests`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-adapter-mcp -am` (`McpExternalServersTest`, against `FakeMcpServer`).
