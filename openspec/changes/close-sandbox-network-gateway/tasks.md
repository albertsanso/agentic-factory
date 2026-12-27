# Tasks

## 1. Close the opening with local containers

- [x] 1.1 Add a test to `SandboxEgressIT` that listens on the host's side of the network and connects from a sandbox to its IPv4 and link-local addresses; verify that it fails before the change, with gVisor
- [x] 1.2 Make the network and the sandbox as design decisions 1 and 2 say; verify that the test and `SandboxEgressIT` pass with and without `ASF_SANDBOX_RUNTIME`, with internet access
- [x] 1.3 Update the `AGENTS.md` of the adapter and the README; verify that they name the Docker version

## 2. The deployment

- [x] 2.1 **(owner)** Decide whether execution removes the gateway through Podman's own API, or the resolver that is left there is accepted and documented; verify that design.md says which

## 3. A cluster

- [x] 3.1 On the cluster of `scripts/cluster.sh`, try from a pod of `asf-sandbox-egress` to reach a listener on its node by the link-local address; verify that it does not connect, or record what does
- [x] 3.2 **(owner)** Decide how a cluster closes it (a required setting of the nodes, tried by `deploy/kubernetes/check.sh`, or another way); verify that a pod of `asf-sandbox-egress` on `scripts/cluster.sh` cannot connect
- [x] 3.3 Run `scripts/verify.sh cluster`; verify that it passes
