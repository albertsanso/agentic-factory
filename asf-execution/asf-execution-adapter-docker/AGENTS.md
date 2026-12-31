# asf-execution-adapter-docker

Implements the port of the containers with the Docker or Podman command line.

## Contents

- `DockerRuntime`: implements `ContainerRuntime`, with an `Isolation` (a kernel of its own from a named runtime, or the host's). With an allow-list it also starts a proxy container `<sandbox>-egress` and an internal network named like the sandbox; `egress(name)` reads the proxy's log

## Rules

- A sandbox for a preview is always on an internal network of its own, without a list too, with a door container `<sandbox>-door` (hardened like the proxy, only `sleep`); `request` runs `java ... door` in it over `exec -i`, to the address of the sandbox. Sandbox, door and proxy live for the application's lifetime, not `asf.sandbox.lifetime`.
- Never trust that the runtime was used: Podman ignores the runtime that a client of its Docker API asks for, without an error. Each new sandbox compares its kernel with that of the host before anything enters it, and is removed if they are equal or one cannot be read. Do not replace this by `inspect`, which says what was asked for.
- The proxy is created, connected to its second network and then started: gVisor sees only the interfaces that are there at the start. It does not ask for the runtime of the sandboxes.
- With its own kernel a sandbox gets four times `processes` as `--pids-limit`, as gVisor counts about two host threads for each process and reaching the limit ends the sandbox.
- Do not weaken the container: no network except through its own proxy (and none at all without an allow-list), no capabilities, non-root, read-only system, memory and process limits, limited lifetime.
- A program reaches a server in its own sandbox on `localhost`, with and without an allow-list, or tests that start one fail: `asf-runsc` sets up the loopback with rootless Podman, and `NO_PROXY` (`ContainerRuntime.NOT_PROXIED`) keeps it off the proxy. The contracts check it.
- A sandbox with an allow-list is only on its own internal network, with no DNS (`--dns 127.0.0.1`); only its proxy is also on the shared outbound network `asf-sandbox-egress`. Sandboxes are never on that network.
- The internal network has no address of the host (Podman `--disable-dns`, Docker gateway mode `isolated`, from 28.0) and the sandbox no IPv6: without both, the host answers there although there is no route out, and the check for "no network" does not find it. The Docker client against the API of Podman, as deployed, gets no network without the address: Podman ignores the option.
- `remove` removes proxy, sandbox and network, each idempotently, and warns with the number of records never returned. Networks carry the label `dev.asf.egress-network`; those without containers are swept at startup and before each start. Another process on the same machine can sweep a network that is being set up, so a start whose network is gone is tried again.
- A sandbox removes itself at any moment. A command about it that fails is reported as `LOST` (and `baseCommit` as empty) if it is gone by then: decide by looking again, never by the text of an error.
- Rootless Podman can fail `rm` with a network error after it removed the container; only a container that is still there is an error.

## Dependencies

- Uses: `asf-execution-core`, `asf-execution-adapter-process`; for its tests `asf-execution-egress-proxy`
- Used by: `asf-execution-runtime`

## Tests

`./mvnw clean verify -pl asf-execution/asf-execution-adapter-docker -am` (`SandboxIT`, which also merges changes, `SandboxEgressIT` and `SandboxPreviewIT` with real containers, all mostly the contracts of `asf-execution-adapter-process`; `SandboxEgressIT` builds the proxy image from the jar of `asf-execution-egress-proxy`, and skips the cases that need a public host without internet access: the proxy never connects to a private address, so a test server in a container cannot be a listed host). `DockerRuntimeTest` uses a script in place of the container tool for a sandbox that ends in the middle of an operation. `AsfRunscTest` tests `deploy/asf-runsc` with stand-ins and needs `jq`. Sandboxes share the host's kernel in these tests unless `ASF_SANDBOX_RUNTIME` names a runtime: `ASF_SANDBOX_RUNTIME=$PWD/deploy/asf-runsc ./mvnw clean verify -pl asf-execution/asf-execution-adapter-docker -am` with rootless Podman, `runsc` with Docker.
