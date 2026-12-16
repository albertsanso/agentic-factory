# asf-tool-gateway-core

Tool registry, role policy, and the way of each call through the ledger.

## Contents

- Package `domain.model`: `ArgumentRule`, `GlobPattern`, `ToolDefinition`, `ToolPolicy`, `ToolResult` (entities and value objects)
- `CallToolCommand`, `ListToolsQuery`, `MayUseToolQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `ToolGateway`: checks, has the call admitted, calls, reports and marks the output; used only by the handlers
- `CanonicalJson`: arguments with sorted keys, for their digest
- `Tool`: outbound port, in package `domain.port`
- `ToolPolicy`: per role the allow-list of tools, the calls that an attempt may make (500 if unset) and the rules on arguments

## Rules

- A new handler must be registered in `ToolGatewayApplication`.
- A role may use only listed tools; a policy that names an unknown tool, or a rule with an unknown tool or argument, fails at startup.
- No tool runs before `ToolCallLedger.admit` answered `ADMITTED`. If admit throws, the call throws. The gateway also asks for a call that it denies itself, so that it is recorded and counted.
- Reporting the end of a call is tried three times and never fails the call: the tool has run.
- What a tool says, errors and replayed results included, is wrapped in `<tool-output-{nonce}>` with 128 random bits per call. What the gateway says itself is not wrapped. The prompts of the roles say what the marker means.
- A rule matches the value as given and as a path relative to `/workspace/repo`. It does not protect files from `run_command`; risk tiers do.
- The reason of a denial names the rule, never the value: it is recorded.
- Return `ToolResult.error` for mistakes the agent can correct. Throw only when the run cannot continue.

## Dependencies

- Uses: `asf-agent-execution-api`, `commons-core`
- Used by: `asf-tool-gateway-adapter-sandbox`, `asf-tool-gateway-mcp-server`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-core -am` (`ToolGatewayTest`, with a fake ledger).
