# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

First slice of an agentic software factory: an intent goes through an outbox and durable DBOS workflows to a Coder and a Tester agent, which change a Git repository inside a sandbox. The result is a patch. Java 25, Maven multi-module, Spring Boot 4, PostgreSQL. [README.md](README.md) says how to run the processes and lists their environment variables.

## Build and test

`JAVA_HOME` must point to JDK 25; a non-interactive shell may not have it set (look under `~/.jdks`). Tests need Docker or Podman. With rootless Podman:

```bash
systemctl --user start podman.socket
export DOCKER_HOST=unix://$XDG_RUNTIME_DIR/podman/podman.sock TESTCONTAINERS_RYUK_DISABLED=true
```

```bash
./mvnw verify                 # everything: unit tests (*Test) and integration tests (*IT)
./mvnw clean verify -Precovery   # adds RecoveryIT, which is not written yet
```

Pass `-am` when building one module. Without it Maven cannot resolve the sibling modules, or silently takes old ones from the local repository:

```bash
# one unit test class
./mvnw test -pl asf-tool-gateway/asf-tool-gateway-core -am -Dtest=ToolGatewayTest -Dsurefire.failIfNoSpecifiedTests=false
# one integration test method
./mvnw clean verify -pl asf-e2e-tests -am '-Dit.test=DeliveryIT#agentsDeliverAnIntent' -Dfailsafe.failIfNoSpecifiedTests=false
# one deployable jar
./mvnw package -pl asf-execution/asf-execution-runtime -am -DskipTests
```

- Use `clean` with `-Dit.test`: otherwise a failure report left in `target/` by an earlier run can fail a module that runs no test this time.
- `-Dit.test` overrides the profile exclusions. Never select `SmokeIT` or use `-Psmoke` without being asked: that test is meant to call the real, billed Claude API. All other tests use `FakeClaude`.
- `ASF_CONTAINER_CLI=docker|podman` forces the container tool in `SandboxIT` and `DeliveryIT`. Without it, `docker` wins if installed.
- The end-to-end tests run the five jars through `Factory`; each process logs to `asf-e2e-tests/target/<module>.log`.
- There is no linter. The one static check is a Maven Enforcer rule that bans frameworks from `api`, `core` and kernel modules.

## Architecture

Code is split by bounded context (`asf-work-management`, `asf-agent-execution`, ...) and inside each by role: `-api` (contract records and interfaces), `-core` (logic, plain Java), `-persistence`, `-rest-api`, `-client` (HTTP implementation of `-api`), `-adapter-*`, `-runtime` (Spring Boot process).

- `api` depends only on `asf-platform-kernel`. `core` may use other contexts' `api`, never their `core`. Only runtimes choose between an in-process implementation and a `client`.
- `core` classes are not Spring components. Runtimes wire them by hand, for the control plane in `ContextConfiguration`, `OrchestratorConfiguration` and `PlatformConfiguration`.

Processes are separated by trust level:

| Runtime | Only one that |
| --- | --- |
| `asf-control-plane-runtime` | holds state (database); hosts work management, run records and the orchestrator |
| `asf-llm-gateway-runtime` | has model credentials |
| `asf-tool-gateway-runtime` | gives agents their tools (MCP), checked per role |
| `asf-execution-runtime` | creates sandboxes |
| `asf-agent-worker-runtime` | runs the agent loop; no database access, claims runs over HTTP |

### One transition per event

State changes append a `DomainEvent` to the outbox in the same transaction. `OutboxRelay` delivers it to a `Subscription`, and `WorkflowStarter` starts a short `DeliveryWorkflow` whose ID is the event ID. It performs one transition chosen by `WorkflowInterpreter` (engine-free, in `asf-orchestrator-core`) and ends; nothing waits inside a workflow. So:

- Delivery is at least once and unordered, and steps can repeat: handlers and commands must be idempotent.
- Events are matched by simple class name, so renaming an event record strands pending ones.
- Change `dbos.application.version` only when the steps of a workflow change.
- The workflow definition (`implement` by `coder`, then `test` by `tester`) is hard-coded in `OrchestratorConfiguration`.

### Runs and sandboxes

A worker claims a run and renews its lease; after three lost attempts the run fails. Each attempt gets its own run token and its own sandbox. When a run succeeds, the control plane collects the diff from the sandbox itself, not from the agent's report, and the next stage starts from a fresh sandbox with that diff applied. Sandboxes have no network and no credentials, and remove themselves when their lifetime ends.

Agent roles are configuration, not code: `config/agents/<role>/prompt.md` and `tools.yaml`. Repositories that intents may name are listed in `config/repositories.yaml`.

Each context owns a database schema with its own Flyway history under `db/migration/<schema>`. A new schema must also be added to the list in `PlatformConfiguration`.

## Planning and documentation

- Work is planned with OpenSpec: `openspec/specs/` is current behaviour, `openspec/changes/<name>/` a planned change (`openspec list`). Tasks marked **(owner)** need the project owner.
- [docs/requirements/project-structure-and-modules.md](docs/requirements/project-structure-and-modules.md) describes the target structure, most of which does not exist yet. Its "First slice" section says what is implemented and what is still simplified.
- [docs/requirements/initial/](docs/requirements/initial/technical-overview.md) holds the original technical overview and UI mockups.
