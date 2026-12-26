# Proposal

## Why

All sandboxes run on the machine of the execution process. Its memory limits how much work goes on at once, and its loss ends all of it.

## What Changes

- Run sandboxes as pods on a Kubernetes cluster, spread over several nodes, as an alternative to the local container tool.
- Require a runtime class with a kernel of its own there (gVisor or Kata).

## Capabilities

### New Capabilities

- `sandbox-cluster`: sandboxes on the nodes of a cluster

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-execution-adapter-kubernetes`, a second implementation of `ContainerRuntime`; `asf-execution-runtime`, which chooses one.
- **Roadmap phase:** 2
- **Depends on:** `isolate-sandboxes-with-microvms`

## Notes for the design

- Only execution needs the cluster. The other processes can stay where they are, with a token that may do no more than manage pods, network policies and their logs in one namespace.
- Podman ignored a runtime without an error, and a runtime class can also point to an ordinary handler. The comparison of kernels in each sandbox applies here too, against the kernel that the node reports.
- A pod always has a network interface. "No network" becomes a network policy, which does nothing if the network plugin of the cluster does not enforce it, so this must be checked as well.
- Containers of one pod share their network, so the egress proxy must be a pod of its own.
- The limit on processes is a setting of the node, not of a pod.
- Nodes need the images from a registry, and the deployment has none on purpose.
- Ended pods stay until someone deletes them, unlike containers with `--rm`.
