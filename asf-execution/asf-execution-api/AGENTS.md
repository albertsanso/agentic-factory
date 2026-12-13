# asf-execution-api

Contract of the sandboxes.

## Contents

- `SandboxApi`: create, run, changes, destroy
- `SandboxSpec`, `SandboxId`, `Command`, `CommandResult`, `ChangeSet`
- `SandboxException`: `REJECTED`, `LOST`, `UNAVAILABLE`

## Rules

- A repository is a configured name, never a URL.
- One sandbox per run attempt.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-core`, `asf-execution-client`, `asf-execution-core`, `asf-execution-rest-api`, `asf-tool-gateway-adapter-sandbox`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`) and `SandboxIT`.
