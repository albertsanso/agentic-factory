# asf-execution-adapter-docker

Implements the ports with the Docker or Podman command line and with Git.

## Contents

- `DockerRuntime`: implements `ContainerRuntime`. With an allow-list it also starts a proxy container `<sandbox>-egress` and an internal network named like the sandbox; `egress(name)` reads the proxy's log
- `GitSourceControl`: implements `SourceControl`
- `Processes`: runs host programs without a shell, with bounded output that stays bytes until it is read as text

## Rules

- Do not weaken the container: no network except through its own proxy (and none at all without an allow-list), no capabilities, non-root, read-only system, memory and process limits, limited lifetime.
- A sandbox with an allow-list is only on its own internal network, with no DNS (`--dns 127.0.0.1`); only its proxy is also on the shared outbound network `asf-sandbox-egress`. Sandboxes are never on that network.
- `remove` removes proxy, sandbox and network, each idempotently, and warns with the number of records never returned. Networks carry the label `dev.asf.egress-network`; those without containers are swept at startup and before each start. Another process on the same machine can sweep a network that is being set up, so a start whose network is gone is tried again.
- Rootless Podman can fail `rm` with a network error after it removed the container; only a container that is still there is an error.
- Git runs on the host here: remove the remote from the checkout, and keep Git messages (they can contain the URL) away from agents.

## Dependencies

- Uses: `asf-execution-core`; for its tests `asf-execution-egress-proxy`
- Used by: `asf-execution-runtime`

## Tests

`./mvnw clean verify -pl asf-execution/asf-execution-adapter-docker -am` (`ProcessesTest`, and `SandboxIT`, which also merges changes, and `SandboxEgressIT` with real containers; the latter builds the proxy image from the jar of `asf-execution-egress-proxy`, and skips the cases that need a public host without internet access: the proxy never connects to a private address, so a test server in a container cannot be a listed host).
