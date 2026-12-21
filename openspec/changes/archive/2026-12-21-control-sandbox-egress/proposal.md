# Proposal

## Why

Sandboxes have no network, so the image of each repository must be rebuilt whenever a dependency changes, and an agent cannot add one. Opening the network without control would let injected instructions send code out.

## What Changes

- Keep denying all traffic by default.
- Let a repository allow named package registries, through a proxy that records requests.

## Capabilities

### New Capabilities

- `sandbox-egress`: which network destinations a sandbox may reach

### Modified Capabilities

None.

## Impact

- **Affected:** `DockerRuntime`, `SandboxService`, `SandboxApi` and `CommandResult`, `SandboxProperties`, `config/repositories.yaml`; a new module `asf-execution-egress-proxy` with its image; `ToolCallReport`, `FinishRunCommandHandler`, `SandboxCleaner` and a new table in `asf-agent-execution`; the tool gateway; `deploy`.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

None. A read-only mirror is not required for this change; design.md lists the remaining risk.
