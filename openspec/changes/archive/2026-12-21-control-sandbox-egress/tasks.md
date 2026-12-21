# Tasks

## 1. Egress proxy

- [x] 1.1 Add module `asf-execution/asf-execution-egress-proxy` (plain Java, no framework, executable jar) to the `asf-execution` parent and verify `./mvnw package -pl asf-execution/asf-execution-egress-proxy -am -DskipTests` builds the jar
- [x] 1.2 Implement the `CONNECT`-only proxy: allow-list of `host:port` (port defaults to 443, host case-insensitive), resolve once and refuse loopback, private, link-local, unique-local, carrier-grade NAT, multicast and unspecified addresses, connect to the checked address, answer plain HTTP with 403, stop after the lifetime given. Verify with unit tests against a local TLS-less echo server: allowed host tunnels, unlisted host and port refused, `localhost` and `10.0.0.1` refused even when listed, plain `GET` refused
- [x] 1.3 Write one JSON line per decision (sequence, time, host, port, decision, reason) to standard output and verify the unit tests parse the lines of each case in 1.2 with increasing sequence numbers
- [x] 1.4 Write `asf-execution-egress-proxy/AGENTS.md`, add its line to `asf-execution/AGENTS.md`, and verify both name the rules (no TLS opening, private addresses always refused)

## 2. Allow-list configuration

- [x] 2.1 Add `egress` (list of `host` or `host:port`) to `SandboxProperties.RepositoryProperties` and the core `Repository` record, validated there (no wildcard, no scheme, port 1–65535), and verify with `SandboxPropertiesTest` and a new `RepositoryTest`
- [x] 2.2 Document `egress` in the comment of `config/repositories.yaml` and in README (which tools read `HTTPS_PROXY`, and that JVM builds need their own proxy settings in the image), and verify the control plane still starts with a repository that has `egress` (`ContextConfiguration` or the control plane's repository properties test)

## 3. Sandbox with a proxy

- [x] 3.1 Add the allow-list to `ContainerRuntime.start`, and the port method `List<EgressRecord> egress(String name)` that returns records after a cursor, with core model `EgressRecord`. Keep `--network none` for an empty list. Verify with `SandboxService` unit tests against a fake runtime
- [x] 3.2 Implement in `DockerRuntime`: per-sandbox internal network (DNS disabled where the tool allows it), hardened proxy container `asf-<run>-<attempt>-egress` on it and on the shared outbound network `asf-sandbox-egress`, sandbox started with the proxy's address in the proxy variables, and `remove` that removes all three idempotently. Verify in `SandboxIT` with Docker and Podman (`ASF_CONTAINER_CLI`)
- [x] 3.3 Implement `egress(name)` with the proxy container's logs and a cursor per sandbox, plus the sweep of `asf-*` networks without containers at startup and before each start, and a warning that counts records not yet returned when a proxy is removed. Verify in `SandboxIT`: two drains return disjoint records, an expired sandbox leaves no network after the next start
- [x] 3.4 Add `asf.sandbox.egress-proxy-image` to `SandboxProperties` and the wiring in `ExecutionApplication`, refusing to start if a repository has `egress` and no image is set. Verify with `SandboxPropertiesTest`
- [x] 3.5 Add `SandboxIT` cases for the spec scenarios: no list means no connection; listed host reachable through the proxy (a test HTTPS server on the outbound network, listed by name); unlisted host refused; the execution process and another sandbox unreachable even when listed; an external name cannot be resolved inside the sandbox. Verify `./mvnw clean verify -pl asf-execution/asf-execution-adapter-docker -am` passes
- [x] 3.6 Update `asf-execution-adapter-docker/AGENTS.md` (the "no network" rule becomes "no network except through its own proxy"), `asf-execution-runtime/AGENTS.md` and `asf-execution/AGENTS.md`, and verify they match the code

## 4. Execution API

- [x] 4.1 Add `EgressRequest` to `asf-execution-api`, the field `egress` to `CommandResult`, and `SandboxApi.egress(SandboxId)` for records not yet returned. Have `SandboxService.run` drain after each program. Verify with `SandboxService` unit tests
- [x] 4.2 Serve them in `asf-execution-rest-api` and `asf-execution-client` (new endpoint with a rule in `SecurityConfiguration` for the control plane only, and a row in `SecurityConfigurationTest`), and verify with the controller and client tests and `SecurityConfigurationTest`

## 5. Recording in the control plane

- [x] 5.1 Add `EgressRequestReport` to `asf-agent-execution-api` and a list of them to `ToolCallReport`. Add a use case `recordegress` in `asf-agent-execution-core` that stores records with or without a tool call and ignores a repeated (run, attempt, sequence). Verify with handler unit tests
- [x] 5.2 Add migration `V13__egress_request.sql` and the persistence package `persistence.egressrequest` (JPA entity, mapper, repository), unique on run, attempt and sequence. Verify with the module's persistence IT
- [x] 5.3 Store the records of a tool call in `finishtoolcall` and send them through `ToolCallController` and `HttpToolCallLedger`. Verify with the existing ledger tests, extended to send two records and repeat them
- [x] 5.4 Drain `SandboxApi.egress` in `FinishRunCommandHandler` before the changes are collected and in `SandboxCleaner` before a destroy, and store the records without a tool call. Verify with their unit tests; a failed drain does not block the finish or the removal
- [x] 5.5 Pass `CommandResult.egress` from `Workspace` and `SandboxTools` into the `ToolCallReport` of the call in the tool gateway. Verify with `ToolGatewayTest`
- [x] 5.6 Update `asf-agent-execution/AGENTS.md`, its persistence and core submodule files, and `asf-tool-gateway/AGENTS.md`, and verify they mention egress records

## 6. Deployment

- [x] 6.1 Build the `asf/egress-proxy` image in `deploy/build.sh` from `deploy/Containerfile`, set `ASF_SANDBOX_EGRESS_PROXY_IMAGE` for execution in `compose.yaml`, and update `deploy/AGENTS.md`. Verify `deploy/build.sh --package` produces the image and `UpgradeIT` still passes (`-Pupgrade`)

## 7. End to end

- [x] 7.1 Add a `DeliveryIT` case (FakeClaude): a repository with `egress` naming a test HTTPS server; the coder runs one command that reaches it and one that tries an unlisted host. Verify the run delivers, and `agent_execution.egress_request` holds one `ALLOWED` and one `REFUSED` record, both tied to the tool call
- [x] 7.2 Run `./mvnw verify` and verify everything passes
- [x] 7.3 Update the "First slice" section of `docs/requirements/project-structure-and-modules.md` (no longer "no network at all") and verify it describes the allow-list and the proxy

## Workflow follow-up

- Archive the change after review, which syncs `specs/sandbox-egress` into `openspec/specs/`.
- Run `python3 openspec/roadmap.py` after archiving.
- Propose a later change for a read-only registry mirror if allowed registries prove too broad.
