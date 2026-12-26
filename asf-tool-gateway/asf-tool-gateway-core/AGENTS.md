# asf-tool-gateway-core

Tool registry, the policy of a run, and the way of each call through the ledger.

## Contents

- Package `domain.model`: `ArgumentRule`, `GlobPattern`, `ToolDefinition`, `ToolPolicy`, `ToolResult` (entities and value objects)
- `CallToolCommand`, `ListToolsQuery`, `MayUseToolQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `ToolGateway`: checks, has the call admitted, calls, reports and marks the output; used only by the handlers
- `ContextSelection`: which files of a repository matter for a run, by rank (standards of the root, of the directories that the change touches or the task names, map, decision records); `ContextPacker`: cuts them to the limit, lists what was left out and marks the pack
- `BuildContextPackCommand` and its handler: reads through `RunSources`, selects, records through `ContextPackLedger` and answers with the pack; `ContextUnreadableException` means no pack, recorded with its reason
- `RunSources` and `RunSource`: outbound ports, in package `domain.port`; `SourceFile` in `domain.model`
- `ExternalToolWatch`: looks at the external servers, reports what they show, and says which digest a server gives now; keeps the last look and the approved definitions. `ObserveServerCommand` and `FindExternalDefinitionQuery`: its way in
- `ExternalServers` (port) with `ExternalDefinition`; `ExternalServerException` for a server that cannot be listed
- `Tool`: outbound port, in package `domain.port`
- `ToolPolicy`: of one run, as its `RunGrant` says: the allow-list of tools, the calls that an attempt may make and the rules on arguments

## Rules

- The same files, change and task give the same parts in the same order. Only the instructions and the change count, never the reports of earlier agents.
- A token is three bytes of UTF-8, and a pack with its marker never exceeds its limit. The marker holds 128 random bits.
- Nothing is answered unless the ledger recorded the pack. A grant without a limit does not touch the sandbox.

- A new handler must be registered in `ToolGatewayApplication`.
- Whatever denies a call of an external tool is decided before `ToolCallLedger.admit`, so that it is counted and recorded and a repeated call still gets its first answer. A look older than a minute is renewed before a call, and another digest denies it.
- An external server that fails is an error for the agent, never an exception: no attempt is lost.
- A run may use only the tools of its grant; the gateway has no agent settings of its own.
- `ToolGateway` is given the catalogue (`ToolCatalogue`, by the runtime, as the core does not depend on its own `-api`) and does not start if its tools differ from it in a name or an argument. Definitions are checked against the same catalogue when the control plane publishes them.
- No tool runs before `ToolCallLedger.admit` answered `ADMITTED`. If admit throws, the call throws. The gateway also asks for a call that it denies itself, so that it is recorded and counted.
- Reporting the end of a call is tried three times and never fails the call: the tool has run.
- What a tool says, errors and replayed results included, is wrapped in `<tool-output-{nonce}>` with 128 random bits per call. What the gateway says itself is not wrapped. The prompts of the agents say what the marker means.
- A rule matches the value as given and as a path relative to `/workspace/repo`. It does not protect files from `run_command`; risk tiers do.
- The reason of a denial names the rule, never the value: it is recorded.
- Return `ToolResult.error` for mistakes the agent can correct. Throw only when the run cannot continue.

## Dependencies

- Uses: `asf-agent-execution-api`, `commons-core`
- Used by: `asf-tool-gateway-adapter-sandbox`, `asf-tool-gateway-mcp-server`, `asf-tool-gateway-runtime`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-core -am` (`ToolGatewayTest`, with a fake ledger).
