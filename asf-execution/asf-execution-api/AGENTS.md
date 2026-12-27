# asf-execution-api

Contract of the sandboxes.

## Contents

- `SandboxApi`: create, run, changes, conflicts, egress, destroy, repositories
- `SandboxSpec`, `SandboxId`, `Command`, `CommandResult`, `EgressRequest` (a request that tried to leave through the proxy: `ALLOWED` or `REFUSED`, with a reason; `CommandResult.egress` holds those since the last result, `SandboxApi.egress` the ones not yet returned), `ChangeSet` (the patch as a `Patch`, with `threeWay` when it is a starting point that may conflict)
- `SandboxMerge`: what a sandbox merges into its start (`SandboxSpec.merge`): the common ancestor and the change to merge, both whole changes since the base commit of the start. `conflicts` names the files that it left in conflict
- For a `PREVIEW` sandbox: `SandboxSpec.application` (port and lifetime), `startApplication` (`ApplicationStart`, `ApplicationStarted`: `READY`, `ENDED` or `NOT_READY`, each with the end of the output) and `request` (`ApplicationRequest`, `ApplicationResponse` with a body that streams and must be closed). `ApplicationWire` holds the JSON heads that the REST adapter and the client exchange
- `SandboxException`: `REJECTED`, `LOST`, `UNAVAILABLE`

## Rules

- A repository is a configured name, never a URL.
- One sandbox per run attempt.
- Read `conflicts` before `changes`: collecting the changes stages the files, which ends the conflicts in the index.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-core`, `asf-work-management-core`, `asf-execution-client`, `asf-execution-rest-api`, `asf-tool-gateway-adapter-sandbox`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`) and `SandboxIT`.
