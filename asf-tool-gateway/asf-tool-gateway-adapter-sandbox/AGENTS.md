# asf-tool-gateway-adapter-sandbox

The file and command tools, run inside the sandbox of the run.

## Contents

- `SandboxTools`: `read_file`, `write_file`, `edit_file`, `run_command`; every result carries the egress requests of the commands it ran (`ToolResult.egress`)
- `Workspace`: creates the sandbox on the first tool use, and only then fetches the change set that the run starts from (`RunAccess.startingChange`)

## Rules

- The container is the security boundary. Still pass paths and values as arguments, never into a shell script; only `run_command` runs agent text in a shell.
- Never silently recreate a lost sandbox: the work in it is gone.
- A grant holds only a reference to the starting change set, so every later call carries no change content: fetch it once, when the sandbox is created. A token that the control plane no longer accepts for the attempt means the run is lost (`SandboxException` `LOST`).
- A new tool or argument also goes into `ToolCatalogue` (`asf-tool-gateway-api`), and into the `agent.yaml` of the agent versions that may use it.

## Dependencies

- Uses: `asf-tool-gateway-core`, `asf-execution-api`
- Used by: `asf-tool-gateway-runtime`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-adapter-sandbox -am` (`SandboxToolsTest`: the first call fetches the change set once and creates the sandbox with it, later calls fetch none).
