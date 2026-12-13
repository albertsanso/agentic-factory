# asf-tool-gateway-adapter-sandbox

The file and command tools, run inside the sandbox of the run.

## Contents

- `SandboxTools`: `read_file`, `write_file`, `edit_file`, `run_command`
- `Workspace`: creates the sandbox on the first tool use

## Rules

- The container is the security boundary. Still pass paths and values as arguments, never into a shell script; only `run_command` runs agent text in a shell.
- Never silently recreate a lost sandbox: the work in it is gone.
- A new tool also has to be listed in `config/agents/<role>/tools.yaml`.

## Dependencies

- Uses: `asf-tool-gateway-core`, `asf-execution-api`
- Used by: `asf-tool-gateway-runtime`

## Tests

`./mvnw test -pl asf-tool-gateway/asf-tool-gateway-adapter-sandbox -am` (`SandboxToolsTest`).
