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

- **Affected:** `DockerRuntime`, `SandboxProperties`, `config/repositories.yaml`, a new proxy process or container.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- An allowed registry can still receive data in request paths. Is a read-only mirror required?
