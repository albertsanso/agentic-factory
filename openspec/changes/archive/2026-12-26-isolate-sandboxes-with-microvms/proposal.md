# Proposal

## Why

Sandboxes are containers that share the kernel of the host. One kernel vulnerability would let generated code reach the host, the container platform and everything that the account of the factory may do.

## What Changes

- Run every sandbox with a kernel of its own: gVisor (`runsc`), started by the container tool that the factory uses already.
- Check in each new sandbox that it does not have the kernel of the host, before any code enters it, and refuse it otherwise.
- **BREAKING** Execution starts sandboxes with isolation by default. Sharing the kernel, as today, becomes an explicit setting for development, which the deployment does not offer.
- **BREAKING** The deployment needs `runsc` on the host a wrapper around it (`asf-runsc`) that applies the limits, as gVisor cannot with rootless Podman, and a Podman service of its own for sandboxes, as Podman ignores the runtime that a client of its Docker API asks for.

Not included: Kubernetes and several nodes, which moved to `run-sandboxes-on-kubernetes`, and virtual machines (Kata, krun). The name of the change is from before that decision: gVisor is a kernel in user space and not a microVM.

## Capabilities

### New Capabilities

- `sandbox-isolation`: strength of the boundary around generated code

### Modified Capabilities

- `factory-deployment`: the deployment runs sandboxes with a kernel of their own, and preparing it fails without the means for that

## Impact

- **Affected:** `DockerRuntime`, `SandboxProperties`, `deploy/` (`prepare.sh`, `compose.yaml`, units for the Podman service), the CI workflows, `SandboxIT`, `SandboxEgressIT`, `ContainmentIT`, `UpgradeIT`, README.
- **Roadmap phase:** 2
- **Depends on:** `package-deployment`
