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
- OpenSSL, to create the [keys and API tokens](#keys-and-users)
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

## Change the workflow

Which stages an intent goes through, with which agent, and how often defects may send the work back, is configuration. [config/workflows](config/workflows) holds one file per version of a workflow. The one that ships is [simple-1.0.0.yaml](config/workflows/simple-1.0.0.yaml):

```yaml
workflow: simple
version: 1.0.0
stages:
  - id: implement
    agent: coder
  - id: test
    agent: tester
    rework:
      stage: implement
      max-rounds: 3
```

- `workflow` and the `id` of each stage are lower-case words with hyphens, and `version` is three numbers.
- Stages run from top to bottom. `agent` is a role: a directory in `config/agents` with a `prompt.md`.
- `rework` is optional. Its `stage` is an earlier stage, to which the defects that this stage finds return, at most `max-rounds` times. Without it, defects block the work item.
- No other settings are supported. A definition that uses one, such as a gate, is rejected and not run without it.

**A change needs a new version.** Add a file with a higher one, such as `simple-1.1.0.yaml`, and restart the control plane; the file name is only a convention. The control plane stores every version when it first sees it, and a stored version never changes: changing only comments or formatting is accepted, anything else stops the start.

**New work starts with the highest version** of the workflow `simple`, or the one that `ASF_WORKFLOW` names, among the files. Versions compare by number, so 1.10.0 is higher than 1.9.0. To go back, remove the newest file and restart.

**Running work keeps its version**, also after you answer, retry or resume it, and after the file of its version is gone. `GET /work-items/{id}` shows it in `workflow`, such as `simple@1.0.0`. It cannot be moved to another version: to run it with a corrected one, cancel it and submit the intent again. You can [fetch its changes](#run) first.

**The control plane does not start with an invalid definition**, names the file and the stage, and publishes none of the new versions. Running work waits until you have corrected it and started it again.

**A new agent role** needs a restart of the agent worker and the tool gateway before the control plane, as each reads the roles when it starts. A role that running work still needs must stay in `config/agents`.

## What the sandbox protects against

Agents run code that nobody has reviewed, and a file in a repository can tell them what to do. The factory assumes that they obey, so these limits are set on the sandbox and not left to the model. Each has a test that runs on every build, with Docker or Podman.

| An agent in its sandbox cannot | Tested by |
| --- | --- |
| Reach the network, including anything that listens on the host | `SandboxIT`, `ContainmentIT` |
| Read the credentials, keys, API tokens or environment of the factory, or learn where the repository was cloned from | `SandboxIT`, `ContainmentIT` |
| Act as root, hold or gain capabilities, or change the system files | `SandboxIT` |
| Use more memory or processes than its limits, or more disk space than its workspace, and so stop other work | `SandboxIT`, `ContainmentIT` |
| Run code outside the sandbox through Git hooks or settings, or change files outside it through links | `ContainmentIT` |
| Hold up its run with a command that does not end, or keep its sandbox past its lifetime | `SandboxIT` |

The tests are [`SandboxIT`](asf-execution/asf-execution-adapter-docker/src/test/java/dev/asf/execution/adapter/docker/SandboxIT.java) and [`ContainmentIT`](asf-e2e-tests/src/test/java/dev/asf/e2e/ContainmentIT.java). They set smaller limits than the [defaults](#configuration).

It does not protect against:

- **A fault in the kernel or the container tool.** A sandbox is a container and shares the host's kernel. It is not a virtual machine.
- **What the patch does after you apply it.** The patch is untrusted work: it can change scripts and build files, and add links that point outside your repository. Review it before you apply or run it.
- **What the agents can read going to Claude.** They can read the whole repository, its history and the sandbox image. Keep secrets out of all three.
- **The account that runs the factory.** Every call needs a [key or token](#keys-and-users), but processes that run under the same account of one machine can read each other's keys, and whoever holds a key can act as that process. All agent workers share one identity: any of them can report on any run.
- **Heavy use of the processor.** Each sandbox has a limit, but no test checks it, and many sandboxes together can use all of the machine.

## Keys and users

Every call to the factory is authenticated. The processes sign their calls with keys of their own, and people and systems call the public API with an API token. No process starts without the keys that it needs, and there is no setting that turns this off.

Create the keys once, from the repository root:

```bash
scripts/identities.sh init
```

It writes into `.asf/`, which Git ignores, readable only by you: a key pair for the control plane, the LLM gateway, the tool gateway and the agent worker, and an empty list of users. A second run creates only what is missing. Then add yourself. The token is printed once and only its hash is stored, so keep it, here in the variable that the commands below use:

```bash
export ASF_TOKEN=$(scripts/identities.sh add-user me operator)
```

| Role | May |
| --- | --- |
| `requester` | submit intents, read all work, and answer, retry, pause, resume and cancel it |
| `operator` | all of that, and change [budgets](#budgets) and list and replay [failed events](#events-that-could-not-be-delivered) |

The users are in `.asf/users.yaml`. To remove one, delete its entry. The control plane reads the file when it starts, so restart it after adding or removing a user; no work is lost.

**On more than one machine**, give each process only its own private key, `.asf/keys/<service>.key`, and each receiver the public keys of its callers:

| Process | Private key | Public keys in `.asf/public-keys` |
| --- | --- | --- |
| Control plane | `control-plane.key` | `agent-worker.pub`, `tool-gateway.pub`, `llm-gateway.pub` |
| LLM gateway | `llm-gateway.key` | `agent-worker.pub` |
| Tool gateway | `tool-gateway.key` | none |
| Execution | none | `control-plane.pub`, `tool-gateway.pub` |
| Agent worker | `agent-worker.key` | none |

The users file belongs to the control plane. The clocks of the machines must be synchronised: a proof of identity is valid for 5 minutes, and clocks that differ by more than a minute stop the calls. The log of the receiver then says that the token has expired or is not valid yet.

**To replace a key**, here that of the agent worker, without stopping work:

1. Create the new key and add its public key to the file of the receivers, which may hold both:

   ```bash
   (umask 077 && openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out .asf/keys/agent-worker.key.new)
   ```

   ```bash
   openssl pkey -in .asf/keys/agent-worker.key.new -pubout >> .asf/public-keys/agent-worker.pub
   ```

2. Restart the receivers, then give the process its new key and restart it:

   ```bash
   mv .asf/keys/agent-worker.key.new .asf/keys/agent-worker.key
   ```

3. Delete the old public key, the first one in `agent-worker.pub`, and restart the receivers.

If a key may have leaked, replace the public key instead of adding to it, so that the old one stops working when the receivers restart.

### Between machines

Tokens can be read on an unencrypted network. The processes therefore listen only on the local machine unless `ASF_BIND_ADDRESS` says otherwise, and a process that listens elsewhere without TLS logs a warning. Put a proxy that ends TLS in front of them, or let them do it themselves, with a certificate whose names include the one in the URLs of its callers:

```bash
export ASF_BIND_ADDRESS=0.0.0.0 SERVER_SSL_CERTIFICATE=file:/etc/asf/tls.crt SERVER_SSL_CERTIFICATE_PRIVATE_KEY=file:/etc/asf/tls.key
```

Give the callers `https` URLs, such as `ASF_CONTROL_PLANE_URL=https://control.example:8080`. If a private certificate authority signed the certificates, the callers must trust it. A Java trust store replaces the list of authorities of the JDK, and the LLM gateway still needs that list to reach Claude, so add your authority to a copy of it:

```bash
cp "$JAVA_HOME/lib/security/cacerts" asf-truststore
```

```bash
keytool -importcert -noprompt -keystore asf-truststore -storepass changeit -alias asf-ca -file ca.crt
```

```bash
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=$PWD/asf-truststore -Djavax.net.ssl.trustStorePassword=changeit"
```

`curl` needs the authority too, with `--cacert ca.crt`.

## Run

Create the [keys and a user](#keys-and-users) first. Run these from the repository root, each process in its own terminal.

1. Database:

   ```bash
   podman run -d --name asf-db -e POSTGRES_USER=asf -e POSTGRES_PASSWORD=asf -e POSTGRES_DB=asf -p 127.0.0.1:5432:5432 docker.io/library/postgres:17-alpine
   ```

2. Control plane:

   ```bash
   java -jar asf-control-plane-runtime/target/asf-control-plane-runtime-0.1.0-SNAPSHOT.jar
   ```

3. LLM gateway. Sign in first with `ant auth login`, or set `ANTHROPIC_API_KEY` in this terminal. It reads the prices of the models from `config/model-prices.yaml` and reports the [usage](#usage-and-cost) of each call to the control plane:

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

An intent must name one of the configured repositories. `curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/repositories` lists their names. An unknown name is rejected with 400, and while the execution process is unreachable, intents are refused with 503.

Submit an intent, then follow the `Location` header until the status is `DONE`, or `BLOCKED` when it [needs you](#blocked-paused-and-unwanted-work). Each intent makes many billed calls to Claude: one for every step an agent takes, up to 100 per run and within its [budgets](#budgets).

```bash
curl -i localhost:8080/intents -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"repository": "my-service", "text": "Validate the IBAN checksum in the payment form"}'
```

The requester of the intent is the user of the token. The commands below need it too, in the shell where `ASF_TOKEN` is set.

Get the result as a patch, with the commit it applies to in the `X-Base-Commit` header:

```bash
curl -i -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/changes
```

Review it before you apply it with `git apply`: an agent wrote it, and no person has looked at it. The agents' reports are in the database:

```bash
podman exec asf-db psql -U asf -d asf -c "select stage, status, result, output from agent_execution.run order by requested_at"
```

### Usage and cost

What the model calls of a work item used and cost, in total and for each of its runs:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/usage
```

```json
{
  "total": {
    "calls": 2,
    "inputTokens": 2100,
    "cacheWriteTokens": 27000,
    "cacheReadTokens": 54000,
    "outputTokens": 3900,
    "costUsd": 0.2322,
    "costComplete": true,
    "models": ["claude-opus-5-5"]
  },
  "runs": [
    {
      "runId": "5f0c6a7e-2b1d-4c53-9a0e-3d2f8b6c1a90",
      "stage": "implement",
      "agentRole": "coder",
      "status": "SUCCEEDED",
      "attempts": 1,
      "calls": 1,
      "inputTokens": 1200,
      "cacheWriteTokens": 18000,
      "cacheReadTokens": 42000,
      "outputTokens": 3100,
      "costUsd": 0.1652,
      "costComplete": true,
      "models": ["claude-opus-5-5"]
    },
    {
      "runId": "c7a4d1e2-8f63-4b0a-b5d9-1e6a2c4f7b38",
      "stage": "test",
      "agentRole": "tester",
      "status": "RUNNING",
      "attempts": 1,
      "calls": 1,
      "inputTokens": 900,
      "cacheWriteTokens": 9000,
      "cacheReadTokens": 12000,
      "outputTokens": 800,
      "costUsd": 0.067,
      "costComplete": true,
      "models": ["claude-opus-5-5"]
    }
  ]
}
```

`calls` counts the model calls that Claude answered, of every attempt of a run, also when the answer could not be used. `inputTokens` are those that no cache served or took, and `models` are the ones that attempted a call. The report includes what was recorded so far, a few moments after each answer. A run without calls shows zeros, and an unknown work item gets an empty report.

The cost is in US dollars. It is computed when the call ends, from the prices in [config/model-prices.yaml](config/model-prices.yaml): uncached input, cache writes that last five minutes and an hour, cache reads and output each have their own price. A later price change does not alter it. When Claude declines a request and another model takes over, both attempts are included. `costComplete` is `false` if a model without a price answered; `costUsd` then adds up only the known costs.

It is not the bill, and can differ from it:

- It can be too high: an attempt that Claude declined before it wrote anything is not always billed, but counts in full here, and credits for a fallback are not modelled.
- It can be too low: of an answer that broke off, only the tokens reported until then are known, and Claude reports the final number of output tokens at the end.
- Discounts and taxes are not modelled.
- Calls are missing if the LLM gateway crashes before it has reported them. It reports them in the background and repeats that while the control plane is unreachable; its log has the figures of every call.

The project owner keeps the prices up to date, through review like the repositories: check them against the [pricing page](https://platform.claude.com/docs/en/about-claude/pricing) whenever `ASF_LLM_MODEL` changes or Claude's prices do, and update the date in the file. The LLM gateway reads the file at startup, and does not start if the model in `ASF_LLM_MODEL` has no price in it.

### Budgets

Every work item has a budget in US dollars, and every run of it another. The LLM gateway checks both before each model call. Unless a person sets others, they are $40 for a work item and $6 for a run. Show them, with what the work item cost so far and what is left of its budget:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/budget
```

```json
{
  "workItemBudgetUsd": 40,
  "runBudgetUsd": 6,
  "costUsd": 0.2322,
  "costComplete": true,
  "leftUsd": 39.7678
}
```

An operator sets both, also while agents work. The new amounts apply from the next model call:

```bash
curl -i -X PUT localhost:8080/work-items/<id>/budget -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"workItemBudgetUsd": 60, "runBudgetUsd": 10}'
```

Both amounts are required and above zero, otherwise the answer is 400. An unknown work item gets 404. To give a new intent its own budgets, set them right after you submit it.

**What counts** is the [recorded cost](#usage-and-cost): every attempt of a run counts towards the budget of the run, and every run of a work item, also for a later stage, a rework round or a retry, towards that of the work item. A call to a model without a price counts as free; `costComplete` then shows `false`, and the limit of 100 calls per run still applies. A work item gets the default budgets that apply at its first model call, and keeps them when the defaults change later.

**A budget can be exceeded by one call.** A call is allowed as long as anything is left, and is not cut off. With the default model and output limit, that is at most $1.28 for the output, plus the input.

**When a budget is used up**, the call is refused without reaching Claude, the run fails and the work item is `BLOCKED`. `blockedReason` says which budget it is, how large it is and what was spent, for example `Stage 'implement' failed: The budget of this run is used up: $6.12 of $6.00 spent`. `BudgetExceeded` is recorded in the outbox; nothing sends a message yet. As for any failed run, the unfinished work of the stage is lost. Raise the budget and then [retry](#blocked-paused-and-unwanted-work). A retry has the full budget of a run again. A retry without raising the budget of a work item that used it up is blocked again, without a model call.

**While the control plane is unreachable**, agents keep working only within what was left when the gateway last checked their run, less what their calls cost since. After that, and for a run that the gateway never checked, a call is answered with 503 and the worker tries again, so the recorded cost decides once the control plane is back. If the outage outlasts the retries of the worker, the attempt is lost.

### Rework rounds

When the Tester finds a defect in the change, the work goes back to the Coder, who gets the findings and the tests that show them. The Tester then checks the result again. One return is a rework round, and the workflow that ships allows 3 of them, so with it an intent whose defects are never solved takes up to 8 runs, each billed, before a person is asked, unless its [budget](#budgets) ends it sooner. After the last round the work item is `BLOCKED` with the open findings. Answer it to say that a finding is wrong or how to solve it, or retry it: either runs the Tester again and allows the full number of rounds again. If the Tester still finds defects, the Coder gets the findings and your answer.

### Blocked, paused and unwanted work

A work item is also `BLOCKED` when a run failed, for example because an agent asked a question or could not finish; `blockedReason` says why. Retry the blocked stage, or answer and run it again:

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/retry
```

```bash
curl -i localhost:8080/work-items/<id>/answer -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"answer": "Use the payment service"}'
```

Either way the stage starts in a fresh sandbox that holds the changes of the earlier stages and nothing from the failed run. The reason and your answer become part of the instructions of this run and of every later one. Both run the blocked stage again; the Coder follows a blocked Tester only if the Tester then finds defects. Each run is billed, and counts towards the [budget](#budgets) of the work item.

Pause a work item that is `RECEIVED` or `IN_PROGRESS`, and resume it later. A run that was already requested still finishes, and its result is kept; the next stage waits until you resume. If that run fails, the item is `BLOCKED`; if it was the last one, the item is `DONE`.

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/pause
```

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/resume
```

Cancel a work item that is not `DONE`. It cannot be undone:

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/cancel
```

The item is `CANCELLED` at once, and its run follows within a second: the agent's tools stop working, its result is ignored and its sandbox is removed. The worker notices only when it next renews its lease, up to 20 seconds later with the default `ASF_RUN_LEASE`, and may make a few more billed model calls until then. If the execution process is down, the sandbox stays until its lifetime ends.

Each of these answers 200 with the work item, 404 for an unknown one, and 409 with its status if that does not allow the action.

### Events that could not be delivered

What happens to a work item next is triggered by an event that the control plane records and then delivers. A delivery that fails is retried after 1 second, then after twice as long each time, up to 5 minutes. After 20 failed attempts, about an hour, the event is set aside: the log has an `ERROR` with its ID, and its work item stays where it is, such as `RECEIVED` or `IN_PROGRESS`, until you act. A failure while the database is down uses up no attempt.

An operator can list the events that were set aside, the longest first and at most 100, each with its content (which names the work item or run) and its last error:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/events/failed
```

Once you have removed the cause, replay one. It is delivered again with all its attempts:

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/events/<eventId>/replay
```

The answer is 202, 404 for an unknown event and 409 for one that is not set aside. To replay everything in the list (run it again if there were more than 100):

```bash
curl -s -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/events/failed | grep -o '{"eventId":"[^"]*","type"' | cut -d'"' -f4 | while read -r id; do curl -si -X POST -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/events/$id/replay"; done
```

Delivered events are removed 30 days after their delivery, or after `ASF_OUTBOX_RETENTION`. Events that are pending or set aside are never removed.

## Upgrade

To a release with authentication, create the [keys and users](#keys-and-users) first; a process does not start without what it needs. Upgrade the callers before their receivers, as an old receiver ignores the tokens: agent workers, tool gateway, LLM gateway, control plane, execution. From the upgrade of the control plane on, people and systems need their API token, and `requester` in the body of an intent is ignored. No workflow has to finish first, as the database and `dbos.application.version` stay the same. To go back, replace the processes in the opposite order: the old releases ignore tokens, keys and users, but need `requester` in the body again.

To a release that retries and removes events, **the first start deletes the events that were delivered more than 30 days ago**. To keep them longer, set `ASF_OUTBOX_RETENTION`, such as `365d`, before that start. No workflow has to finish first, as `dbos.application.version` stays the same, and events that are pending are delivered at once. Going back needs no preparation: the old release ignores what was added to the database. It retries the events that were set aside, for ever, as it did before. Deleted events do not come back.

To a release with workflows from configuration, deploy `config/workflows` with the control plane. It also reads the names of the roles from `config/agents` now; if you start it outside the repository root, set `ASF_WORKFLOWS_DIR` and `ASF_AGENTS_DIR`. The steps of a workflow change, so let the old control plane [finish its open workflows](#open-workflows) before you replace it. Agent workers and gateways stay. Work items from before the upgrade follow `simple@1.0.0`, which does what was built in before.

To go back, finish the open workflows again. It works only while every unfinished work item follows `simple@1.0.0`, because the old release runs its built-in workflow for all of them; this must count 0:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from work_management.work_item where status not in ('DONE', 'CANCELLED') and (workflow_name, workflow_version) <> ('simple', '1.0.0')"
```

To a release with budgets, upgrade the control plane before the LLM gateway: an older control plane answers 404 to a budget check, and the gateway would refuse every call as that of an unknown run. An older gateway works with the new control plane, without budgets. No workflow has to finish first, as `dbos.application.version` stays the same. Work items from before the upgrade get the default budgets at their next model call, and what they cost before counts; one that already cost more than the default is blocked until its budget is raised. To go back, replace the LLM gateway first and then the control plane; the old release ignores the budgets.

To a release that meters model usage, upgrade the control plane before the LLM gateway: an older control plane answers 404 to a report of usage, and the gateway drops it as that of an unknown run. An older gateway works with a newer control plane, without metering. The new gateway needs `config/model-prices.yaml` before it starts, with a price for its model, and `ASF_CONTROL_PLANE_URL` if the control plane is not on the default port. No workflow has to finish first, and going back needs no preparation. Runs from before the upgrade show no calls.

To a release with rework rounds, upgrade the control plane before the agent workers: an older control plane answers 404 to a report of defects, and the run is repeated. Older workers work with a newer control plane. Upgrade `config/agents` together with the workers, because an older worker rejects a report of defects as unusable. No workflow has to finish first, as `dbos.application.version` stays the same.

Going back to a release from before rework rounds works only while no run is `DEFECTS_FOUND` and no event `DefectsFound` is pending: the old release cannot load such a run, and marks the event as delivered without acting on it. Since finished runs keep their status, this is in practice possible only until the first defect is found.

Going back to a release from before retry, cancel and pause (`dbos.application.version` 1) works only while no work item is `PAUSED` or `CANCELLED` and no run is `CANCELLED`: it does not know these values.

### Open workflows

A release that changes the steps of a workflow has a new `dbos.application.version`, and the control plane does not continue workflows that another version started. Before you replace it, let the old control plane run until this counts 0, which takes well under a second once no new events arrive; blocked and paused work has no open workflow:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from dbos.workflow_status where status in ('PENDING', 'ENQUEUED')"
```

## Configuration

Every call is authenticated with [keys and API tokens](#keys-and-users), and the processes listen only on the local machine by default. What each agent role may do is in `config/agents/<role>/tools.yaml`.

| Variable | Process | Default | Purpose |
| --- | --- | --- | --- |
| `ASF_DB_URL`, `ASF_DB_USER`, `ASF_DB_PASSWORD` | Control plane | local `asf` database | PostgreSQL connection |
| `ASF_EXECUTOR_ID` | Control plane | `local` | Unique, stable ID per replica, used by DBOS to recover workflows |
| `ASF_RUN_LEASE` | Control plane | `60s` | How long a run waits for a silent worker before another one takes it |
| `ASF_WORK_ITEM_BUDGET_USD`, `ASF_RUN_BUDGET_USD` | Control plane | `40`, `6` | Default [budgets](#budgets) of a work item and of each of its runs, above zero |
| `ASF_OUTBOX_RETENTION` | Control plane | `30d` | How long [delivered events](#events-that-could-not-be-delivered) are kept, above zero |
| `ASF_WORKFLOWS_DIR` | Control plane | `config/workflows` | [Workflow definitions](#change-the-workflow), read at startup |
| `ASF_WORKFLOW` | Control plane | `simple` | The workflow that new work follows |
| `ASF_LLM_MODEL`, `ASF_LLM_EFFORT` | LLM gateway | `claude-opus-5-5`, `high` | Model and effort for all agents |
| `ASF_LLM_MAX_OUTPUT_TOKENS` | LLM gateway | `64000` | Longest answer to one model call |
| `ASF_MODEL_PRICES_FILE` | LLM gateway | `config/model-prices.yaml` | [Prices](#usage-and-cost) of the models, read at startup |
| `ASF_LLM_GATEWAY_PORT` | LLM gateway | `8081` | Port |
| `ASF_TOOL_GATEWAY_PORT`, `ASF_EXECUTION_PORT` | Tool gateway, execution | `8082`, `8083` | Ports |
| `ASF_CONTAINER_CLI` | Execution | `docker` | `docker` or `podman` |
| `ASF_REPOSITORIES_FILE` | Execution | `config/repositories.yaml` | The repositories that agents may work on |
| `ASF_SANDBOX_MEMORY`, `ASF_SANDBOX_CPUS` | Execution | `4g`, `2` | Limits per sandbox; its files are in memory and count towards the limit |
| `ASF_MAX_MODEL_CALLS` | Agent worker | `100` | Ends a run that takes too many steps |
| `ASF_CONTROL_PLANE_URL` | Agent worker, tool gateway, LLM gateway | local port | Where to find the control plane |
| `ASF_LLM_GATEWAY_URL`, `ASF_TOOL_GATEWAY_URL` | Agent worker | local ports | Where to find the gateways |
| `ASF_EXECUTION_URL` | Control plane, tool gateway | local port | Where to find the execution process |
| `ASF_AGENTS_DIR` | Agent worker, tool gateway, control plane | `config/agents` | Agent prompts and tool lists, read at startup; the control plane reads only the names of the roles |
| `ASF_WORKER_CONCURRENCY` | Agent worker | `4` | Runs performed at the same time |
| `ASF_BIND_ADDRESS` | All except the agent worker | `127.0.0.1` | Address to listen on; [TLS](#between-machines) is needed beyond the local machine |
| `ASF_SERVICE_KEY_FILE` | All except execution | `.asf/keys/<service>.key` | [Private key](#keys-and-users) with which the process signs its calls |
| `ASF_SERVICE_PUBLIC_KEYS_DIR` | Control plane, LLM gateway, execution | `.asf/public-keys` | Public keys of the callers, `<service>.pub` |
| `ASF_USERS_FILE` | Control plane | `.asf/users.yaml` | The users of the public API and their roles |
