# asf-tool-gateway-runtime

Spring Boot process, port 8082.

## Contents

- `ToolGatewayApplication`: wiring of buses, MCP servlet, tools and HTTP clients
- `ExternalServersConfiguration`: reads `asf.tool-servers-file` and the credential of each server (`asf.tool-credentials-dir`), and looks at each server on a timer of its own (`asf.tool-observation-interval`, at most 60s)
- `SecretLogFilter`: drops any log line that would hold a credential; `TracedExternalServers`: the span of an external call

## Rules

- External servers never count for readiness. A missing credential stops the start and names the server.
- `TracedTool` adds the span of each tool call: name and sizes, never content.
- Health is on `ASF_MANAGEMENT_PORT` (9082) without a token; ready while the control plane and the execution process answer.
- It signs its calls with the private key in `ASF_SERVICE_KEY_FILE` (`.asf/keys/tool-gateway.key`) and does not start without it. Its own callers are checked by the run token only, so it has no Spring Security.
- It has no agent settings: tools, limit and rules come with the `RunGrant` of each run. It does not start if its tools differ from `ToolCatalogue`.
- The calls of the ledger time out after 10 seconds, and a timeout is not repeated; a lost connection is (`RepeatedCall`, in the clients).
- No database: run data comes from the control plane.

## Dependencies

- Uses: `asf-tool-gateway-api`, `asf-tool-gateway-mcp-server`, `asf-tool-gateway-adapter-sandbox`, `asf-tool-gateway-adapter-mcp`, `asf-agent-execution-client`, `asf-execution-client`, `asf-platform-security`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-runtime -am` (`IdentityTest`: no start without its key; `ShippedToolsTest`: the tools are those of the catalogue; `RunPolicyTest`: each run sees and may call the tools of its grant; `UnadmittedCallTest`: a call that cannot be admitted fails the request and runs nothing; `LostReplicaTest`: what is asked again, and that a call whose admission was lost does not run; `TracesTest`; `ContextPackPromptTest`; `ExternalServersTest`: credentials, servers that are down, one timer each, and no credential in a log at any level); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).
