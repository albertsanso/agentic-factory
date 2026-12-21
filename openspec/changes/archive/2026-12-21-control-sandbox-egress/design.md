# Design

## Context

`DockerRuntime.start` runs every sandbox with `--network none`, so the image of a repository must already hold all its dependencies (see proposal.md, Why). Sandboxes are siblings of the factory processes on the host's container tool: execution creates them through the Docker or rootless Podman socket. They are not inside the Compose networks of `deploy/compose.yaml`.

Constraints that shape the approach:

- Execution has no database and calls no other process; it holds no private key.
- Commands reach a sandbox only through `SandboxApi.run`. Agents call it via the tool gateway (`SandboxTools` → `Workspace`). Each tool call is admitted and finished through `ToolCallLedger` in the control plane (`asf-agent-execution`), which stores it without content.
- The control plane collects the diff of a finished attempt (`FinishRunCommandHandler`) and destroys sandboxes, retrying failed removals (`SandboxCleaner`).
- `api` modules depend only on the kernel, so `asf-agent-execution-api` cannot use types of `asf-execution-api`.
- Only rootless Podman is supported for deployment. Development and tests also use Docker.

## Goals / Non-Goals

**Goals:**

- A repository lists the hosts that its sandboxes may reach. Without a list, nothing changes: `--network none`.
- No sandbox can reach a factory process, another sandbox, the host, or any private address, whatever the list says.
- Every request that tries to leave a sandbox through the proxy is stored in the control plane with run, attempt, host, port and decision, and with the tool call that caused it where there is one.

**Non-Goals:**

- Decrypting TLS or filtering by method or path. A read-only mirror of registries is a later change (see Risks).
- Egress for the tools of the factory itself (Git, `tar`), which run without network as today.
- Events or gates on refused requests. The records can be queried; governance does not act on them yet.
- Showing egress records in a UI.

## Decisions

### 1. One proxy container and one network per sandbox

For a repository with an allow-list, `DockerRuntime.start`:

1. creates an internal network `asf-<run>-<attempt>` (`--internal`, and without DNS where the tool allows it: `--disable-dns` on Podman),
2. starts the proxy container `asf-<run>-<attempt>-egress` on that network and on a shared outbound network `asf-sandbox-egress` (created once, not internal),
3. reads the proxy's address on the internal network and starts the sandbox on that network only, with `HTTPS_PROXY`, `HTTP_PROXY`, their lower-case forms and `NO_PROXY=` pointing at that address. It uses no name, so the sandbox needs no DNS.

The proxy is hardened like the sandbox (no capabilities, non-root, read-only, memory and process limits, `--rm`) and stops by itself after the sandbox's lifetime. `remove` removes the sandbox, the proxy and the network, and does nothing for parts that are already gone. Networks that outlive their containers (the containers removed themselves at the end of their lifetime) are deleted by a sweep of `asf-*` networks without containers, run when execution starts and before each `start`.

*Alternative: one shared proxy on a shared internal network, with a credential per sandbox.* Rejected: rootless Podman cannot keep containers on one network apart, so sandboxes of different runs could reach each other, and the proxy would have to hold every run's list. With one proxy per sandbox, the proxy is configured with its run and list at start and needs no login and no shared state.

### 2. The proxy is a small Java program of our own

New module `asf-execution/asf-execution-egress-proxy`: plain Java, no framework, a `main` that takes the run, attempt, allowed `host:port` pairs and lifetime from its arguments. It accepts `CONNECT host:port` only and tunnels the bytes without reading them. Plain HTTP requests are refused with 403 and recorded. For a `CONNECT` it:

1. refuses a host:port that is not listed (exact host names, case-insensitive; the port defaults to 443),
2. resolves the name itself and refuses if any address is loopback, private, link-local, unique-local, carrier-grade NAT, multicast or unspecified (this covers `host.containers.internal`, the Compose networks and other sandboxes),
3. connects to the address it checked, so a second lookup cannot return a different one (DNS rebinding).

It writes one JSON line to standard output per decision: sequence number, time, host, port, decision (`ALLOWED`, `REFUSED`) and reason (`NOT_LISTED`, `PRIVATE_ADDRESS`, `NOT_CONNECT`, `UNRESOLVED`). The image `asf/egress-proxy` is built from the same `deploy/Containerfile` as the processes. Execution gets its name from `asf.sandbox.egress-proxy-image`.

*Alternatives: Squid or tinyproxy.* Rejected: Squid's ACLs can block private addresses, but neither tool checks the address it connects to against the one it checked, and both log in their own formats. They would also add a package and image that the project does not build today, against the deploy rule of building images where they run from pinned bases. A Java proxy uses the base image that is already there, and unit tests can test it.

### 3. Records travel with the command that caused them

- The core of execution reads the proxy's new log lines after each program it runs for `SandboxService.run` (port method `ContainerRuntime.egress(name)`, implemented with `logs` of the proxy container). It keeps a cursor per sandbox: the highest sequence number returned. `CommandResult` gains `List<EgressRequest> egress`.
- The tool gateway passes them on in `ToolCallReport`, as a list of a new record in `asf-agent-execution-api`, so the request is stored with the tool call.
- Records not yet returned (from a background process that outlives its command, or from before a restart of execution) are returned by a new `SandboxApi.egress(SandboxId)`. The control plane calls it in `FinishRunCommandHandler` before it collects the changes, and in `SandboxCleaner` before it destroys a sandbox. They are stored without a tool call.
- `asf-agent-execution` stores them in a new table `agent_execution.egress_request` (run, attempt, sequence, tool call or null, time, host, port, decision, reason), unique on run, attempt and sequence. A repeat is ignored, so a cursor that execution lost on restart only causes duplicates that are dropped.

*Alternative: the control plane fetches all records at the end.* Rejected: it loses records if the sandbox expires or execution restarts first, and it cannot tie a request to the tool call that made it. *Alternative: log and trace only.* Rejected: it gives no record that an auditor can query.

### 4. The allow-list lives in `config/repositories.yaml`

```yaml
my-service:
  url: ...
  image: ...
  egress: [registry.npmjs.org, repo.maven.apache.org, "pypi.org:443"]
```

`SandboxProperties.RepositoryProperties` and the core `Repository` record gain the list; `Repository` validates it (host names without wildcards, optional port 1–65535). It is passed to `ContainerRuntime.start`. The control plane ignores the field as it ignores `image`.

## Risks / Trade-offs

- [An allowed registry can receive data in request paths or in uploads, since TLS is not opened] → Lists name read-mostly registries, and the operator chooses them per repository. Each tunnel is recorded with its host. A read-only pull-through mirror is the stronger fix and is left to a later change.
- [DNS on the internal network could forward queries out, which would leak data] → Disable DNS on the network where the tool can, and pass the proxy by address. `SandboxIT` asserts that a sandbox cannot resolve an external name.
- [A background process can make requests after its command ended] → They are returned by `SandboxApi.egress` and stored without a tool call. Requests made after the last drain and before removal are lost, because the proxy is removed with the sandbox. Execution logs a warning with their count when it removes a proxy with lines it has not returned.
- [One more JVM per sandbox] → Small heap (`-Xmx48m`) and the memory limit of the proxy container. Only repositories with a list pay for it.
- [Tools that ignore `HTTPS_PROXY` (Maven, Gradle, JVM builds) fail] → They fail closed, which is safe. The repository image has to configure them (for example `MAVEN_OPTS` or `settings.xml` proxy). README says so.
- [Networks and proxy containers left behind by a crash] → The proxy ends with its lifetime like the sandbox. The network sweep removes empty networks.

## Migration Plan

Nothing changes for repositories without `egress`. Deploy builds and loads the new `asf/egress-proxy` image along with the others. Rollback: remove `egress` from a repository, or roll back the release; the new table is additive.
