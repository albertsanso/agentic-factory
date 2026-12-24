# asf-tool-gateway-adapter-sandbox

The file and command tools, run inside the sandbox of the run.

## Contents

- `SandboxTools`: `read_file`, `write_file`, `edit_file`, `run_command`; every result carries the egress requests of the commands it ran (`ToolResult.egress`)
- `SandboxRunSources`: reads the commit, the files, the paths of the staged change and file contents for a context pack
- `Workspace`: creates the sandbox on its first use (context pack or tool), and only then fetches the change set that the run starts from (`RunAccess.startingChange`) and, for a run that resolves a conflict, what is merged into it (`RunAccess.startingMerge`)

## Rules

- A context pack is read from the Git objects of `HEAD`, never from the working tree, and nothing there is written. It has 30 seconds in all. A rejected request is `ContextUnreadableException`; a lost or unreachable sandbox stays a `SandboxException`.
- `Workspace.open` is called once for each request, as the grant of a request does not change when the sandbox is created.

- The container is the security boundary. Still pass paths and values as arguments, never into a shell script; only `run_command` runs agent text in a shell.
- Never silently recreate a lost sandbox: the work in it is gone.
- A grant holds only a reference to the starting change set, so every later call carries no change content: fetch it once, when the sandbox is created. A token that the control plane no longer accepts for the attempt means the run is lost (`SandboxException` `LOST`).
- A new tool or argument also goes into `ToolCatalogue` (`asf-tool-gateway-api`), and into the `agent.yaml` of the agent versions that may use it.

## Dependencies

- Uses: `asf-tool-gateway-core`, `asf-execution-api`
- Used by: `asf-tool-gateway-runtime`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-adapter-sandbox -am` (`SandboxToolsTest`: the first call fetches the change set once and creates the sandbox with it, later calls fetch none; `SandboxRunSourcesTest`; `SandboxRunSourcesIT`, against a real container, for which `asf-execution-adapter-docker` is a test dependency).
