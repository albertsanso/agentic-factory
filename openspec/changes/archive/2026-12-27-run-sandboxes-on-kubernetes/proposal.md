# Proposal

## Why

All sandboxes run on the machine of the execution process. Its memory limits how much work goes on at once, and its loss ends all of it.

## What Changes

- Run sandboxes as pods on a Kubernetes cluster, spread over several nodes, as an alternative to the local container tool. A setting of the execution process chooses one of them.
- Require runtime classes there that give a sandbox a kernel of its own and, unless its repository lists hosts, no network at all. Each sandbox is checked for both before the repository enters it.
- Notice when the output of a command in a pod is incomplete, instead of taking it for the result.
- Ship what the cluster needs: a namespace with its rules, an account with few rights, and a check of the nodes.

## Capabilities

### New Capabilities

- `sandbox-cluster`: sandboxes on the nodes of a cluster

### Modified Capabilities

None. What `sandbox-isolation`, `sandbox-egress`, `sandbox-lifecycle` and `sandbox-commands` require holds on both platforms; on a cluster "the host" is the node that runs the sandbox.

## Impact

- **Affected:** New `asf-execution-adapter-kubernetes`, a second implementation of `ContainerRuntime`; new `asf-execution-adapter-process`, with what both adapters share; `asf-execution-egress-proxy`, which also checks the network of a pod; `asf-execution-runtime`, which chooses a platform; `deploy/`, `scripts/verify.sh` and CI.
- **New dependencies:** `kubectl` in the image of the execution process; a registry that the nodes can pull from, only for those who use a cluster; `kind` for the tests.
- **Roadmap phase:** 2
- **Depends on:** `isolate-sandboxes-with-microvms`

## Out of scope

- The five processes and PostgreSQL on the cluster. They stay where they are.
- Clusters whose nodes the operator cannot configure, such as managed offerings with a fixed gVisor. See decision 3 of the design.
- Preview environments (`provide-preview-environments`).
