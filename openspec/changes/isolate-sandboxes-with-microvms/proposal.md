# Proposal

## Why

Sandboxes are containers that share the kernel of the host. One kernel vulnerability would let generated code reach the host and the container platform. Sandboxes also all run on the machine of the execution process.

## What Changes

- Run sandboxes with their own kernel boundary (gVisor or Kata) on Kubernetes.
- Spread them over several nodes.

## Capabilities

### New Capabilities

- `sandbox-isolation`: strength of the boundary around generated code

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-execution-adapter-kubernetes`; `ContainerRuntime`.
- **Roadmap phase:** 2
- **Depends on:** `package-deployment`
