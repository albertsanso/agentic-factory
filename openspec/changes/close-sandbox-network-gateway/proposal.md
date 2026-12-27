# Proposal

## Why

With local containers, a sandbox of a repository with an `egress` list can reach more than its proxy. The internal network that it shares with the proxy has an address on the host's side, and the bridge has an IPv6 link-local address. Both answered from a sandbox with rootless Podman on 2026-12-27. With a rootful engine these are addresses of the host, so its services that listen on all addresses answer generated code. The `sandbox-egress` specification says that such a connection fails.

## What Changes

- The internal network of a sandbox is made without an address of the host.
- A sandbox with a list of hosts has no IPv6.
- A test tries both addresses from inside a sandbox.
- A node of a cluster needs IPv6 switched off for the links to pods, and the check of the nodes tries it.

## Capabilities

### Modified Capabilities

- `sandbox-egress`: a sandbox does not reach its host by any address of its network

## Impact

- **Affected:** `asf-execution-adapter-docker`, `deploy/kubernetes/check.sh`, `scripts/cluster.sh`, the README.
- **New for operators:** with Docker, repositories with an `egress` list need Docker 28.0 or later; on a cluster, a setting of the nodes.
- **Roadmap phase:** 2
- **Depends on:** nothing

## Out of scope

- Podman's resolver in the deployment (design decision 3).
