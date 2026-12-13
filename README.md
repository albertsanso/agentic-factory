# Agentic software factory

First slice of the factory described in [project structure and modules](docs/requirements/project-structure-and-modules.md). An intent goes through the outbox and durable DBOS workflows to two agents, a Coder and a Tester. They work on a Git repository inside a sandbox, and the result is a patch that you can review and apply.

| Process | Port | Role |
| --- | --- | --- |
| Control plane | 8080 | Work items, workflows and the queue of agent runs |
| LLM gateway | 8081 | The only process with Claude credentials |
| Tool gateway | 8082 | Offers the agents their tools over MCP and checks what each role may use |
| Execution | 8083 | The only process that creates sandboxes |
| Agent worker | none | Claims runs from the control plane and performs them |

The factory never changes your repository: it works on a clone.

## Requirements

- JDK 25, with `JAVA_HOME` pointing to it
- Git
- `commons-core` and the in-memory buses from [albertsanso/commons](https://github.com/albertsanso/commons) in the local Maven repository: clone it and run `mvn install`, because they are not on Maven Central
- Docker or Podman, for PostgreSQL and the sandboxes
- A UTF-8 locale for the execution process, to run it
- Claude credentials for the LLM gateway, to run it (not needed for the tests, except the [smoke test](#smoke-test))

## Build and test

```bash
./mvnw verify
```

The Maven wrapper downloads Maven 3.9 on first use, so you do not need to install it. The tests start PostgreSQL and real sandboxes, and use a fake Claude endpoint, so they cost nothing. The first run downloads the sandbox image. With rootless Podman, start its socket and point Testcontainers to it first:

```bash
systemctl --user start podman.socket
export DOCKER_HOST=unix://$XDG_RUNTIME_DIR/podman/podman.sock TESTCONTAINERS_RYUK_DISABLED=true
```

The sandbox and end-to-end tests use `docker` if it is installed, otherwise `podman`. Set `ASF_CONTAINER_CLI` to force one of them.

| Container tool | Tested where |
| --- | --- |
| Docker | GitHub Actions on Ubuntu 24.04: [on every push and pull request](.github/workflows/build.yml), and [every night with the recovery test](.github/workflows/recovery.yml) |
| Rootless Podman | On a development machine, by hand; CI does not run it |

## Smoke test

The smoke test lets the agents finish a small demo program with the real Claude API. **It costs money**, so it runs only when you start it: never in `./mvnw verify`, and never in CI.

1. Set a spending limit in the Claude Console, as a second barrier behind the one in the test. On [Spend limits](https://platform.claude.com/spending/spend-limits), set a monthly limit for the organization, or for a [workspace](https://platform.claude.com/settings/workspaces) that you use for this.

2. Sign in with the [`ant` CLI](https://platform.claude.com/docs/en/cli-sdks-libraries/cli/quickstart), in the workspace with the limit:

   ```bash
   ant auth login
   ```

   Or set `ANTHROPIC_API_KEY` to a key of that workspace. If the variable is set, it is used instead of the sign-in.

3. Start the test from the repository root, with Docker or Podman set up as for [the other tests](#build-and-test):

   ```bash
   ./mvnw clean verify -Psmoke -pl asf-e2e-tests -am -Dit.test=SmokeIT -Dfailsafe.failIfNoSpecifiedTests=false
   ```

Without working credentials it stops at once and says so. Otherwise it writes `asf-e2e-tests/target/smoke-report.json` with the result, the cost, the tokens and the models that answered. The test stops sending requests before they could cost more than $2 in total; a request that a fallback model takes over is billed for both attempts, so a run can end above that by about the cost of one answer.

## Add a repository

List the repositories that agents may work on in [config/repositories.yaml](config/repositories.yaml):

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        url: /home/me/dev/my-service
        image: localhost/my-service-sandbox
```

The sandbox has no network, so the image must hold everything the build needs. Without `image`, the sandbox has only a JDK, Maven and Git, and agents can edit code but not build a project that has dependencies. For a Maven project, build the image from a file like this in the root of the repository:

```dockerfile
FROM docker.io/library/maven:3-eclipse-temurin-25
COPY . /src
RUN cd /src && mvn -B verify -Dmaven.repo.local=/deps && rm -rf /src && chmod -R a+rX /deps
ENV MAVEN_ARGS="-B -o -Dmaven.repo.local=/tmp/m2 -Dmaven.repo.local.tail=/deps"
```

Rebuild it when the dependencies change. Keep secrets out of the repository and the image: the agents can read both, and what they read goes to Claude.

## Run

Run these from the repository root, each process in its own terminal.

1. Database:

   ```bash
   podman run -d --name asf-db -e POSTGRES_USER=asf -e POSTGRES_PASSWORD=asf -e POSTGRES_DB=asf -p 127.0.0.1:5432:5432 docker.io/library/postgres:17-alpine
   ```

2. Control plane:

   ```bash
   java -jar asf-control-plane-runtime/target/asf-control-plane-runtime-0.1.0-SNAPSHOT.jar
   ```

3. LLM gateway. Sign in first with `ant auth login`, or set `ANTHROPIC_API_KEY` in this terminal:

   ```bash
   java -jar asf-llm-gateway/asf-llm-gateway-runtime/target/asf-llm-gateway-runtime-0.1.0-SNAPSHOT.jar
   ```

4. Execution. With Podman, also set `ASF_CONTAINER_CLI=podman`. It needs a UTF-8 locale and refuses to start without one, because Java would replace non-ASCII characters in commands with `?`. A desktop terminal usually has one; a service or a container often does not. To set it, where `LC_ALL` and `LC_CTYPE` would override `LANG`:

   ```bash
   export LANG=C.UTF-8
   unset LC_ALL LC_CTYPE
   ```

   Then start it:

   ```bash
   java -jar asf-execution/asf-execution-runtime/target/asf-execution-runtime-0.1.0-SNAPSHOT.jar
   ```

5. Tool gateway:

   ```bash
   java -jar asf-tool-gateway/asf-tool-gateway-runtime/target/asf-tool-gateway-runtime-0.1.0-SNAPSHOT.jar
   ```

6. Agent worker:

   ```bash
   java -jar asf-agent-worker/asf-agent-worker-runtime/target/asf-agent-worker-runtime-0.1.0-SNAPSHOT.jar
   ```

Submit an intent, then follow the `Location` header until the status is `DONE` or `BLOCKED`. Each intent makes many billed calls to Claude: one for every step an agent takes, up to 100 per run.

```bash
curl -i localhost:8080/intents -H 'Content-Type: application/json' -d '{"requester": "me", "repository": "my-service", "text": "Validate the IBAN checksum in the payment form"}'
```

Get the result as a patch, with the commit it applies to in the `X-Base-Commit` header:

```bash
curl -i localhost:8080/work-items/<id>/changes
```

Review it before you apply it with `git apply`: an agent wrote it, and no person has looked at it. The agents' reports are in the database:

```bash
podman exec asf-db psql -U asf -d asf -c "select stage, status, result, output from agent_execution.run order by requested_at"
```

## Configuration

Apart from the run token for tools, the APIs have no authentication yet, so they listen only on the local machine. What each role may do is in `config/agents/<role>/tools.yaml`.

| Variable | Process | Default | Purpose |
| --- | --- | --- | --- |
| `ASF_DB_URL`, `ASF_DB_USER`, `ASF_DB_PASSWORD` | Control plane | local `asf` database | PostgreSQL connection |
| `ASF_EXECUTOR_ID` | Control plane | `local` | Unique, stable ID per replica, used by DBOS to recover workflows |
| `ASF_RUN_LEASE` | Control plane | `60s` | How long a run waits for a silent worker before another one takes it |
| `ASF_LLM_MODEL`, `ASF_LLM_EFFORT` | LLM gateway | `claude-opus-5-5`, `high` | Model and effort for all agents |
| `ASF_LLM_MAX_OUTPUT_TOKENS` | LLM gateway | `64000` | Longest answer to one model call |
| `ASF_LLM_GATEWAY_PORT` | LLM gateway | `8081` | Port |
| `ASF_TOOL_GATEWAY_PORT`, `ASF_EXECUTION_PORT` | Tool gateway, execution | `8082`, `8083` | Ports |
| `ASF_CONTAINER_CLI` | Execution | `docker` | `docker` or `podman` |
| `ASF_REPOSITORIES_FILE` | Execution | `config/repositories.yaml` | The repositories that agents may work on |
| `ASF_SANDBOX_MEMORY`, `ASF_SANDBOX_CPUS` | Execution | `4g`, `2` | Limits per sandbox; its files are in memory and count towards the limit |
| `ASF_MAX_MODEL_CALLS` | Agent worker | `100` | Ends a run that takes too many steps |
| `ASF_CONTROL_PLANE_URL` | Agent worker, tool gateway | local port | Where to find the control plane |
| `ASF_LLM_GATEWAY_URL`, `ASF_TOOL_GATEWAY_URL` | Agent worker | local ports | Where to find the gateways |
| `ASF_EXECUTION_URL` | Control plane, tool gateway | local port | Where to find the execution process |
| `ASF_AGENTS_DIR` | Agent worker, tool gateway | `config/agents` | Agent prompts and tool lists, read at startup |
| `ASF_WORKER_CONCURRENCY` | Agent worker | `4` | Runs performed at the same time |
| `ASF_BIND_ADDRESS` | All except the agent worker | `127.0.0.1` | Address to listen on |
