# asf-execution-api

Contract of the sandboxes.

## Contents

- `SandboxApi`: create, run, changes, egress, destroy, repositories
- `SandboxSpec`, `SandboxId`, `Command`, `CommandResult`, `EgressRequest` (a request that tried to leave through the proxy: `ALLOWED` or `REFUSED`, with a reason; `CommandResult.egress` holds those since the last result, `SandboxApi.egress` the ones not yet returned), `ChangeSet` (with `threeWay` when it is a starting point that may conflict; missing, as from an older release, it is `false`)
- `SandboxException`: `REJECTED`, `LOST`, `UNAVAILABLE`

## Rules

- A repository is a configured name, never a URL.
- One sandbox per run attempt.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-core`, `asf-work-management-core`, `asf-execution-client`, `asf-execution-rest-api`, `asf-tool-gateway-adapter-sandbox`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`) and `SandboxIT`.
