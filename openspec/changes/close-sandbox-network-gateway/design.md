# Design

## Context

See proposal.md. A sandbox without a list of hosts has no network and is not affected. The check for "no network" (no route to addresses that are never used) passes with and without the opening.

## Decisions

### 1. The network has no address of the host

| Client | Option of `network create` |
| --- | --- |
| `podman` | `--disable-dns` |
| `docker` | `--opt com.docker.network.bridge.gateway_mode_ipv4=isolated` |

The client is asked which it is by whether its `network create` knows `--disable-dns`. Nothing on the network is addressed by name. The proxy resolves public names over its other network.

### 2. A sandbox behind a proxy has no IPv6

`--sysctl net.ipv6.conf.all.disable_ipv6=1`. An internal network alone keeps the link-local address of the bridge. A gVisor sandbox without a network has no IPv6 either.

### 3. The deployment keeps the resolver

The deployment runs the `docker` client against the Docker API of rootless Podman (`compose.socket.yaml`). That API ignores every option that would remove the gateway, with a warning (tried with Podman 5.7.0). The IPv6 setting works through it, so the link-local address is closed there; the IPv4 gateway is not. With rootless Podman, which `asf-runsc` requires, what listens there is Podman's own resolver, in Podman's network namespace and not on the host.

The owner accepted that on 2026-12-27. *Alternative:* execution calls Podman's own API over the socket to make the network (`dns_enabled: false`, tried: a container made through the Docker API then has no gateway). That is a second way of speaking to the container tool, in the process that holds the socket, to close a resolver that answers only about the sandbox's own network.

### 4. On a cluster the nodes close it, and `check.sh` tries it

A pod of `asf-sandbox-egress` reached the kubelet of its node by the link-local address of the node's end of its link, although the policies deny all egress and the IPv4 address of the node timed out (tried on 2026-12-27 with `scripts/cluster.sh`). The check at the start of a sandbox tries IPv4 only. A pod cannot switch IPv6 off itself: Kubernetes does not allow that setting by default.

The operator sets `net.ipv6.conf.default.disable_ipv6=1` on the nodes, and the node's end of a new pod's link then has no IPv6 address. `scripts/cluster.sh` sets it on the test cluster. A sandbox cannot learn the node's address, so only `deploy/kubernetes/check.sh` finds a node without it: a pod on the node's network, in a namespace of its own, lists the addresses, and a pod behind a proxy tries each on the port of the kubelet. It tries the path and not the setting, so another way of closing it passes. The owner decided so on 2026-12-27.

## Risks / Trade-offs

- [An operator does not run `check.sh`, or adds a node later] → Nothing else finds it, as with the limits of pods. The README names the setting among what a node needs.
- [Docker 27 or earlier] → The option is from 28.0. An older daemon refuses the value or ignores it; the README names the version, and the test fails on a daemon that leaves the address.
