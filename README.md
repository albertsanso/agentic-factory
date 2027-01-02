# Agentic software factory

First slice of the factory described in [project structure and modules](docs/requirements/project-structure-and-modules.md). An intent goes through the outbox and durable DBOS workflows to agents. An Analyst turns it into a [specification](#specifications), which you approve before any code is written; a Coder, a Tester and two reviewers then work on a Git repository inside a sandbox, and the result is a patch that you can review and apply. A change that is risky enough first waits for people to [approve it](#gates-and-approvals). For a repository on GitHub, the approved change also becomes a [pull request](#pull-requests).

| Process | Port | [Health](#health) | Role |
| --- | --- | --- | --- |
| Control plane | 8080 | 9080 | Work items, workflows and the queue of agent runs |
| LLM gateway | 8081 | 9081 | The only process with Claude credentials |
| Tool gateway | 8082 | 9082 | Offers the agents their tools over MCP, checks what each role may use, and has each call counted and recorded |
| Execution | 8083 | 9083 | The only process that creates sandboxes |
| Agent worker | none | 9084 | Claims runs from the control plane and performs them |

The factory never changes your repository: it works on a clone. Only for a repository that you connect to [GitHub](#pull-requests) it pushes one branch of its own, `asf/<work item>`, and opens a pull request. People merge it, unless a project lets the factory [merge low-risk changes](#merging-without-a-person) by itself, which nothing does until somebody turns it on.

## Requirements

- JDK 25, with `JAVA_HOME` pointing to it
- Git, 2.40 or later for the control plane if it follows [pull requests](#pull-requests)
- OpenSSL, to create the [keys and API tokens](#keys-and-users)
- `commons-core` and the in-memory buses from [albertsanso/commons](https://github.com/albertsanso/commons) in the local Maven repository: clone it and run `mvn install`, because they are not on Maven Central
- Docker or Podman, for PostgreSQL and the sandboxes
- [gVisor](#isolate-sandboxes) on Linux, for sandboxes with a kernel of their own; the execution process needs it unless you tell it to share the host's, and the tests run without it
- A UTF-8 locale for the execution process, to run it
- Node 22.22 or later with npm, only for the [web portal](#web-portal) and its tests; everything else builds and runs without it
- Claude credentials for the LLM gateway, to run it (not needed for the tests, except the [smoke test](#smoke-test))

## Build and test

```bash
scripts/verify.sh all
```

This runs the same tests as CI, many of them side by side, which takes much less time than `./mvnw verify`. It runs one shard of the tests for every 3 GB of free memory, at most one for every two processors (`ASF_VERIFY_JOBS` sets the number). Each shard has its copy of the build in `target/verify/<shard>`, where its logs stay, and writes its output to `target/verify/<shard>.log`. `scripts/verify.sh RecoveryIT` runs the recovery test, alone. Its part `portal` needs Node, and downloads the browser that it uses the first time (about 100 MB, into `~/.cache/ms-playwright`). `./mvnw verify` runs everything but the tests of the portal one after another and works too, without Node.

The Maven wrapper downloads Maven 3.9 on first use, so you do not need to install it. The tests start PostgreSQL and real sandboxes, and use a fake Claude endpoint, so they cost nothing. The first run downloads the sandbox image. With rootless Podman, start its service without an idle timeout and point Testcontainers to it first. Do not use `podman.socket` for the tests: it stops the service after 5 idle seconds, and Testcontainers then fails with "Broken pipe" on its next call after a long test.

```bash
systemctl --user stop podman.socket podman.service
podman system service --time=0 &
export DOCKER_HOST=unix://$XDG_RUNTIME_DIR/podman/podman.sock TESTCONTAINERS_RYUK_DISABLED=true
```

`scripts/verify.sh` needs none of this: it starts a Podman service of its own, with a container store in memory (much faster than one on disk when many containers run at once), and removes both at the end. The images it needs are read from your usual store.

The sandbox and end-to-end tests use `docker` if it is installed, otherwise `podman`. Set `ASF_CONTAINER_CLI` to force one of them.

Their sandboxes share the host's kernel unless `ASF_SANDBOX_RUNTIME` names a runtime of [gVisor](#isolate-sandboxes), so that they need nothing new. With gVisor installed, `scripts/verify.sh all` also runs the part `isolation`, the tests of the sandbox boundary with isolated sandboxes; without it, it says that it left that part out. CI always runs it.

The part `cluster` runs the sandbox tests on a Kubernetes cluster of its own, which [scripts/cluster.sh](scripts/cluster.sh) makes with `kind` and removes, with `ClusterIT`, which delivers an intent there and stops a node. It needs `kind` 0.33.0, `kubectl`, and Docker or rootless Podman, and with Docker a machine without swap (`sudo swapoff -a`); `all` leaves it out and says why where the cluster cannot be made. Where the nodes apply limits, it first checks them with `deploy/kubernetes/check.sh`. With rootless Podman the nodes apply no limits of pods, so that check and the two tests of limits are skipped there; CI runs them with Docker.

| Container tool | Tested where |
| --- | --- |
| Docker | GitHub Actions on Ubuntu 24.04: [on every pull request and every push to `main`](.github/workflows/build.yml), [every night with the recovery test](.github/workflows/recovery.yml) |
| Rootless Podman | On a development machine, by hand, and [every night with the upgrade test](.github/workflows/upgrade.yml) of the [deployment](#deploy-with-containers) |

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

**What it cost.** On 22 December 2026, with the workflow `simple@1.2.0` (Coder, Tester, Reviewer and Security agent), `claude-opus-5-5` finished the demo task in one round, all four stages, in 2 minutes and 14 seconds: 20 calls and **$0.49**, of which 75% of the input came from the cache. The [default budgets](#budgets) are $40 for a work item and $6 for a run, so one round used about 1% of the first. A work item whose defects are never solved takes up to 17 runs before a person is asked, so budget for several times this amount where the tasks are larger than the demo.

Without working credentials it stops at once and says so. Otherwise it writes `asf-e2e-tests/target/smoke-report.json` with the result, the cost, the tokens and the models that answered. The test stops sending requests before they could cost more than $2 in total; a request that a fallback model takes over is billed for both attempts, so a run can end above that by about the cost of one answer.

## Isolate sandboxes

The execution process gives each sandbox a kernel of its own with [gVisor](https://gvisor.dev), a kernel in user space, so that a flaw of the host's kernel does not let generated code out. It checks each new sandbox: one that has the kernel of the host, or whose kernel cannot be read, is removed before the repository enters it, and no weaker one takes its place. Linux on x86_64 is needed.

Install the pinned release of `runsc`, and `asf-runsc`, into `/usr/local/bin`:

```bash
sudo scripts/install-runsc.sh
```

Then set up your container tool:

- **Docker** needs gVisor registered as a runtime, which is named `runsc`, the default of `ASF_SANDBOX_RUNTIME`:

  ```bash
  sudo /usr/local/bin/runsc install && sudo systemctl restart docker
  ```

- **Rootless Podman** cannot run `runsc` as it is: gVisor cannot set limits with the cgroups of a user. `asf-runsc` ([deploy/asf-runsc](deploy/asf-runsc)) creates each sandbox in a systemd scope with the limits and tells gVisor to leave cgroups alone; without the limits it starts nothing. It also gives a sandbox without a network its `localhost`, which gVisor leaves out there. It needs `jq`, `ip` (iproute2) and a systemd user manager. It is a copy: install it again when a release changes it. Register it, which does not change your default runtime:

  ```bash
  mkdir -p ~/.config/containers/containers.conf.d && cp deploy/containers/asf-runsc.conf ~/.config/containers/containers.conf.d/
  ```

  Start the execution process with `ASF_SANDBOX_RUNTIME=asf-runsc`. A host without systemd cannot isolate with rootless Podman; use Docker there.

To check, this prints a kernel other than that of `uname -r` (with Docker, `--runtime runsc`):

```bash
podman run --rm --runtime asf-runsc --network none docker.io/library/alpine uname -r
```

**Without gVisor**, on a development machine, set `ASF_SANDBOX_ISOLATION=shared-kernel` for the execution process. Sandboxes are then ordinary containers, and the process warns about it at every start. The [deployment](#deploy-with-containers) has no such setting.

**What differs in an isolated sandbox.** Builds are slower, about 1.5 times for the Maven build that was measured. A sandbox that goes over its memory or process limit ends as a whole, and its run reports a lost sandbox. Images that need what gVisor lacks, such as io_uring or nested containers, do not work, and no repository can be exempted. The limit of processes counts threads of gVisor on the host, so execution allows four times `asf.sandbox.processes` of them.

**Update gVisor** by changing the release and its checksum in [scripts/install-runsc.sh](scripts/install-runsc.sh), running `scripts/verify.sh isolation`, and installing it again on each host.

## Sandboxes on a cluster

Sandboxes can run as pods on a Kubernetes cluster, spread over several nodes, instead of as containers on the machine of the execution process. The five processes and PostgreSQL stay where they are. A setting of the execution process chooses one of the two, and it never falls back to the other.

**What the cluster needs.** You must be able to configure its nodes, so a managed offering with a fixed gVisor will not do.

- On each node that is to run sandboxes: `runsc` and `containerd-shim-runsc-v1` of the release that [scripts/install-runsc.sh](scripts/install-runsc.sh) pins, in `/usr/local/bin`, and two handlers of containerd. `asf-sandbox` runs gVisor with `network = "none"` in its `runsc` configuration (`ConfigPath`), `asf-sandbox-egress` with its usual network. [scripts/cluster.sh](scripts/cluster.sh) shows both.
- The label `asf.dev/sandbox=true` on those nodes, `podPidsLimit` in the configuration of their kubelet, and `runsc` not set to ignore cgroups.
- No swap on those nodes. A sandbox can otherwise use more memory than the limit of its pod: the excess is swapped out. Kubernetes refuses to start on a node with swap unless its kubelet has `failSwapOn: false`.
- A network plugin that enforces network policies and keeps a pod from its own node. Calico and the plugin of `kind` do. Only sandboxes of repositories with an `egress` list need this.
- No IPv6 link-local address of the node on the links to pods, as no network policy holds there: `net.ipv6.conf.default.disable_ipv6=1` on the node, in a file of `/etc/sysctl.d` so that it stays, set before the pods start. A cluster whose pods use IPv6 needs another way. Only sandboxes of repositories with an `egress` list need this.
- The namespace, runtime classes, policies and account of the factory: `kubectl apply -k deploy/kubernetes`. One namespace belongs to one factory.
- A registry that the nodes can pull from, with `asf/scanner` and `asf/egress-proxy` (`deploy/build.sh --push <registry>`, with a tag of its own for each build: a node keeps the image of a tag that it already has), and the images of your repositories. Credentials for pulling belong to the `default` service account of the namespace; execution never has them.

Check the nodes with your own rights before you use them. It names each node and what is wrong with it, among them a node that applies no limits or that a sandbox reaches by IPv6, which nothing else finds. The image of the repository that you may name after the proxy needs Git and `curl`:

```bash
deploy/kubernetes/check.sh <registry>/asf/egress-proxy:<tag>
```

**The account of execution.** It may manage sandboxes in its namespace and read nodes, nothing else. Write its kubeconfig, with a token of limited life (30 days unless you ask otherwise; the cluster may give less), and run this again before the token ends, which the script prints. A token that ended shows as an execution process that is not ready.

```bash
deploy/kubernetes/kubeconfig.sh ~/.config/asf/kubeconfig
```

**Settings of execution.** `ASF_SANDBOX_PLATFORM=kubernetes` and `ASF_SANDBOX_KUBECONFIG` with that file; the usual `~/.kube/config` is never used. `ASF_SANDBOX_ISOLATION=shared-kernel` does not go with a cluster: the process does not start. Memory, processors, workspace size, lifetime and images are the settings of both platforms; a sandbox requests all its memory and `asf.sandbox.kubernetes.cpu-request` (500m) of a processor. `asf.sandbox.processes` has no effect; `podPidsLimit` limits processes. It needs `kubectl` on its `PATH`.

**How much fits.** Work does not wait for room: when no node has any, a start fails after `asf.sandbox.kubernetes.start-timeout` (4 minutes) and uses up an attempt of its run. Set the number of workers times `ASF_WORKER_CONCURRENCY`, with the parallel tasks and scans that they cause, to what the nodes hold: about their memory divided by `ASF_SANDBOX_MEMORY`.

**Changing platform.** Stop the workers and let their runs end first: sandboxes of the other platform are not found, and their runs would count as lost. No data changes, so going back is removing the setting again.

In the [deployment](#deploy-with-containers), a cluster needs no [socket for sandboxes](#the-container-socket), so leave out its step 3, and no process then has a container socket. Set `ASF_SANDBOX_PLATFORM=kubernetes`, `ASF_HOST_KUBECONFIG` (the file above, as an absolute path) and `ASF_REGISTRY` in `deploy/.env`, which a new installation may create with just these lines, and `ASF_TAG` if your images have another tag than `dev`. To go back, remove `ASF_SANDBOX_PLATFORM` and set up step 3. Either way, then replace the containers:

```bash
deploy/compose.sh down
```

```bash
deploy/prepare.sh
```

```bash
deploy/compose.sh up -d
```

**What a sandbox on a cluster protects against.** The same as a local one, and it is checked in each sandbox before the repository enters it: a kernel of its own from gVisor, and without an `egress` list no network at all, not even to its node. With a list, a container that runs before the repository's image tries that the proxy is reachable and that neither another port of it nor the node is, by IPv4. The node's IPv6 link-local address is tried by `check.sh` only. A sandbox is refused, with the runtime class and node in the message, if any of this does not hold. The limits of memory and processes are not visible from inside, and nor is the node's IPv6 address; only `check.sh` finds a node that does not apply the limits or that answers there. A node that reports a false kernel version is not detected.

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

By default the sandbox has no network, so the image must hold everything the build needs. To let builds download dependencies, list the hosts of the registries that they use, and no others:

```yaml
      my-service:
        url: /home/me/dev/my-service
        egress: [registry.npmjs.org, pypi.org, "repo.maven.apache.org:443"]
```

A sandbox of a repository with `egress` has no network either, except a proxy of its own (the image `asf/egress-proxy`, which `ASF_SANDBOX_EGRESS_PROXY_IMAGE` names; `deploy/build.sh` builds it). The proxy tunnels `CONNECT` requests to the listed hosts (port 443 unless a port is given) and refuses everything else, and it never connects to a private address, so a sandbox cannot reach the factory, the host or another sandbox, whatever the list says. The network between the two has no address of the host, and the sandbox no IPv6; with Docker this needs Docker 28.0 or later. With the [deployment](#deploy-with-containers), Podman's own name resolver, which runs in the network namespace of Podman and not on the host, still answers the sandbox. On a cluster the [nodes must be set up](#sandboxes-on-a-cluster) for this. It does not open TLS, so it cannot tell a download from an upload: list read-mostly registries only. The sandbox finds the proxy in `HTTPS_PROXY` and `HTTP_PROXY`, with `localhost` and `127.0.0.1` left out by `NO_PROXY`, so that tests reach a server that they start. Most tools (`curl`, `pip`, `npm`, `git`) read these variables; JVM builds (Maven, Gradle) ignore them, so the image must hold their own proxy settings, for example a `settings.xml` or `MAVEN_OPTS` with `-Dhttps.proxyHost` and `-Dhttps.proxyPort` read from those variables. Every request, allowed or refused, is stored in `agent_execution.egress_request` with the run, the host and the tool call that made it. Execution refuses to start if a repository has `egress` and no proxy image is set.

The image must still hold what the build cannot download, and the agents are told that there is no network. Without `image`, the sandbox has only a JDK, Maven and Git, and agents can edit code but not build a project that has dependencies. For a Maven project, build the image from a file like this in the root of the repository:

```dockerfile
FROM docker.io/library/maven:3-eclipse-temurin-25
COPY . /src
RUN cd /src && mvn -B verify -Dmaven.repo.local=/deps && rm -rf /src && chmod -R a+rX /deps
ENV MAVEN_ARGS="-B -o -Dmaven.repo.local=/tmp/m2 -Dmaven.repo.local.tail=/deps"
```

Rebuild it when the dependencies change. Keep secrets out of the repository and the image: the agents can read both, and what they read goes to Claude.

To preview a change in the browser, or to have the factory run end-to-end tests against it, say how the application starts:

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        url: /home/me/dev/my-service
        image: localhost/my-service-sandbox
        preview:
          build: [mvn, -q, -o, package, -DskipTests]
          start: [java, -jar, target/app.jar]
          port: 8080
          ready: /health
          start-timeout: 2m
        end-to-end:
          command: [npx, playwright, test]
```

`build` is optional and has 10 minutes. `start` runs in the repository directory through no shell; the application must listen on `port` on all addresses, not only the loopback, and is ready once `ready` answers with a status below 400, within `start-timeout` (2 minutes by default, at most 5). `end-to-end` is optional, needs `preview`, and its `command` has 10 minutes; it reaches the application on `localhost`. Both run in the sandbox of the repository, so **the image must hold everything they need, a browser included**: for Playwright, for example, install the browsers and their system libraries while the image is built (`npx playwright install --with-deps chromium`, with `PLAYWRIGHT_BROWSERS_PATH` set to a directory that all users can read). Only the control plane reads `preview` and `end-to-end`; both need `ASF_SANDBOX_EGRESS_PROXY_IMAGE`.

To let the factory measure the test coverage of a repository itself, say how:

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        url: /home/me/dev/my-service
        image: localhost/my-service-sandbox
        coverage:
          command: [mvn, -q, -o, verify]
          report: target/site/jacoco/jacoco.xml
          format: jacoco
```

`command` runs without a shell in a fresh sandbox of the repository, with the change applied (and once without it, for each base commit), and has 10 minutes. `report` is a path inside the repository, and `format` is `jacoco` or `lcov`. The totals are read from the `LINE` counters of JaCoCo and from the `LF` and `LH` lines of lcov; a report that counts no line at all blocks the work item. Only the control plane reads `coverage`. It is used by the checks `tests` and `coverage-gain` and by [`min-coverage`](#checks-of-a-change), and [requests for tests](#raise-the-test-coverage-of-a-path) need it.

## Previews

A person can start a preview of the change of a work item and open it, while it waits for approval or its pull request is open, if its repository says [how its application starts](#add-a-repository). `POST /work-items/{id}/preview` starts one, `GET` shows its state and `DELETE` stops it; requesters and operators start and stop, auditors may look. A preview follows the change at the same address: a new version at a gate or on the branch of the pull request replaces the old one once it is ready, and if it does not start, the preview has failed and the old one is not shown in its place. It ends when the work ends, when somebody stops it or when its time is over.

| Variable | Default | |
| --- | --- | --- |
| `ASF_PREVIEW_LIFETIME` | `4h` | how long a preview lives; it cannot be prolonged, only started again |
| `ASF_PREVIEW_MAX` | `2` | previews at once |
| `ASF_PREVIEW_URL` | | the address of previews, a pattern such as `https://*.preview.example.net`; `*` stands for the work item |
| `ASF_PREVIEW_PORT` | `8085` | the port of the control plane for previews |

Without `ASF_PREVIEW_URL`, previews are at `http://*.preview.localhost:8085` if `ASF_PUBLIC_URL` is empty or on this machine, and otherwise nobody can start one. Give them a domain other than that of the portal: a script of a preview can set a cookie for the domain above its own. The control plane does not start if the two hosts are the same or one lies under the other. A preview needs the memory of a sandbox, and twice that while a new version replaces the old one; count them when you choose the number of agent workers.

**Opening one** takes a session of the [web portal](#web-portal), not an API token: `POST /work-items/{id}/preview/visits` returns an address that works once, within 60 seconds. Every request to the preview then checks that the session still stands and that the person has access to the project, so signing out ends it too. The application sees no cookie of the factory, and a page of it can load from and send to its own address only. Agents wrote that page: nobody should type a real password into it. WebSockets and service workers are refused, and what an application loads from a CDN does not arrive.

## Change the workflow

Which stages an intent goes through, with which agent, and how often defects may send the work back, is configuration. [config/workflows](config/workflows) holds one file per version of a workflow. The one that new work follows is [simple-2.0.0.yaml](config/workflows/simple-2.0.0.yaml). [standard-1.0.0.yaml](config/workflows/standard-1.0.0.yaml) has the same stages and asks people one tier earlier, for [projects](#projects) that choose it. [standard-1.1.0.yaml](config/workflows/standard-1.1.0.yaml) adds who approves the scope of their [iterations](#iterations). [planned-1.0.0.yaml](config/workflows/planned-1.0.0.yaml) splits the work into [tasks](#tasks-that-run-in-parallel) that run at the same time. [simple-1.2.0.yaml](config/workflows/simple-1.2.0.yaml) is the same without a [specification](#specifications); [simple-1.1.0.yaml](config/workflows/simple-1.1.0.yaml) has no checks and no review, and [simple-1.0.0.yaml](config/workflows/simple-1.0.0.yaml) no gate either:

```yaml
workflow: simple
version: 2.0.0
description:
  title: Simple
  use: >-
    For ordinary products. The requester approves a specification before any code is written, and people approve risky changes.
feedback-to: implement
stages:
  - id: specify
    agent: analyst
    gate:
      return-to: specify
      approvers:
        requester: 0
  - id: implement
    agent: coder
  - id: test
    agent: tester
    rework:
      stage: implement
      max-rounds: 3
    exit:
      checks: [secrets, code, dependencies, tests]
      fail-on: high
  - id: review
    agent: reviewer
    rework:
      stage: implement
      max-rounds: 3
    exit:
      fail-on: high
  - id: security
    agent: security
    rework:
      stage: implement
      max-rounds: 3
    exit:
      fail-on: high
    gate:
      return-to: implement
      approvers:
        code-owner: 2
        security: 3
```

- `workflow` and the `id` of each stage are lower-case words with hyphens, and `version` is three numbers.
- Stages run from top to bottom. `agent` is a role: a directory in `config/agents` with at least one [version](#agents).
- `description` is optional and says to people what the version is for, where they [choose one for a project](#projects). It is not published: you can change it without a new version.
- `rework` is optional. Its `stage` is an earlier stage, to which the defects that this stage finds return, at most `max-rounds` times. Without it, defects block the work item.
- `gate` is optional and keeps the work item waiting for people after the stage has succeeded. Each entry of `approvers` names an approver role and the lowest [risk tier](#risk-tiers) at which its approval is needed; below every tier in the list the stage passes without a person. After the last stage the [policy](#risk-tiers) can ask for more roles, also where there is no gate, and a definition can never ask for fewer. If a person asks for changes instead, the work returns to `return-to`, which is this stage or an earlier one. See [gates and approvals](#gates-and-approvals).
- `signature: true` in a `gate`, or in `iterations`, makes approvals there count only as [signatures](#signed-approvals). Left out, it is false, as in every shipped version so far. With it, `iterations` needs `scope-approvers`.
- `requester` is a built-in approver, the person who submitted the intent. It can only be the single approver, from tier 0, of the first stage, whose agent writes a [specification](#specifications); and a stage with such an agent must be the first and have exactly this gate. No other gate can name it.
- `feedback-to` is optional and names the stage to which [feedback from the pull request](#review-on-github) returns. Without it, that is the first stage.
- `exit` is optional and holds the stage until its criteria are met, before its gate opens: see [checks of a change](#checks-of-a-change). It needs `rework`, as unmet criteria must lead somewhere. `fail-on` is `low`, `medium` or `high`; `checks` (`secrets`, `code`, `dependencies`, `tests`, `test-only`, `coverage-gain`) and `min-coverage` (a percentage) are optional.
- `tasks` is optional and makes a stage carry out the [tasks of a plan](#tasks-that-run-in-parallel), at most `max-parallel` of them (1 to 8) at the same time. The stage right before it must be the only one whose agent writes a plan, without `gate` or `exit`, and a stage after it must verify the result. Nothing after the plan may return to it or before it, so `feedback-to` must name the stage with `tasks` or a later one.
- `result` is optional, `change`, `review` or `diagnosis`, and `change` if it is left out. `diagnosis` is for [failed builds](#diagnose-a-failed-build). `review` is for [reviews of pull requests that people wrote](#review-a-pull-request-of-a-person): its stages report findings and never send work back, so none of them may have `rework`, `exit` or `gate`, their agents must have `changes: discard`, and there is no `feedback-to`.
- `iterations` is optional and says how [iterations](#iterations) work in projects that follow the version: `required` (false if left out; `true` leaves them no continuous flow), `scope-approvers`, the approver roles that decide about a scope, and `change-approvers`, those that decide about a change of it, the same if left out. Its first stage must write a specification.
- No other settings are supported. A definition that uses one, also within `gate` or `exit`, is rejected and not run without it.

**A change needs a new version.** Add a file with a higher one, such as `simple-2.1.0.yaml`, and restart the control plane; the file name is only a convention. The control plane stores every version when it first sees it, and a stored version never changes: changing only comments, formatting or the `description` is accepted, anything else stops the start.

**New work starts with the version that its [project](#projects) chose.** In the default project, that is the highest version of the workflow `simple`, or the one that `ASF_WORKFLOW` names, among the files; a [review](#review-a-pull-request-of-a-person) with the highest version of `review`, or the one that `ASF_REVIEW_WORKFLOW` names; a [request for tests](#raise-the-test-coverage-of-a-path) with the highest version of `tests`, or the one that `ASF_TESTS_WORKFLOW` names. The control plane does not start if the workflow for intents or for tests results in a review, or the one for reviews in a change, or if the one for tests can deliver a change that was not held to test code. Versions compare by number, so 1.10.0 is higher than 1.9.0. To go back, remove the newest file and restart.

**Running work keeps its version**, also after you answer, retry or resume it, and after the file of its version is gone. `GET /work-items/{id}` shows it in `workflow`, such as `simple@1.1.0`. It cannot be moved to another version: to run it with a corrected one, cancel it and submit the intent again. You can [fetch its changes](#run) first.

**The control plane does not start with an invalid definition**, names the file and the stage, and publishes none of the new versions. Running work waits until you have corrected it and started it again.

**A new agent role** needs its [folder](#agents) in `config/agents` and a restart of the control plane, which reads both.

### Edit a workflow in the portal

Operators can change a workflow without a file, a pull request or a restart: **Workflows** in the [portal](#web-portal), or the API below. A version from the portal is stored in the database only. The files in `config/workflows` remain the source of the templates that ship with the factory, and the default project, reviews and requests for tests follow the files alone.

**Drafts.** A draft starts from a published version that results in a change, under the name of its workflow or a new one for a workflow of your own. There is one draft for each name, shared by all operators: a save names the revision that was read, and the second of two is refused. A draft may be incomplete, has at most 20 stages and a stage at most 10 rework rounds, and no work item uses it.

```bash
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/workflow-drafts/simple/check
```

**What the check shows.** The check runs when a draft is saved and again when it is published, and stores nothing:

- whether the draft is a valid definition, by the rules of definition files
- every way that work can take through it, with the rules by which work really moves on: where a change would be delivered without a check or approval that the policy or the risk class of a chosen project demands, or after an agent changed it again
- who is asked at each [risk tier](#risk-tiers), and how many runs a work item can have without a decision of a person
- the difference to the base, what has *less control* than the base, and which risk classes could not choose it
- whether each project that you chose could follow it
- what it would have meant for the latest 100 work items of the workflow that ended in the last 90 days: who would have been asked, which checks would run, which would have run out of rework rounds, and an estimate of the cost of a work item

**What it cannot show.** The comparison with recent work is computed from what was recorded. No agent runs, so it says nothing about how well agents do in the new process. The cost is an estimate from the average cost of each agent; an agent that did no work in the sample, or a model without a price, makes it a lower bound. Move one project first and look at its work.

**Numbers.** The factory numbers these versions: one based on `simple@2.0.0` becomes `simple@2.0.1000`, the next `simple@2.0.1001`, and a new workflow starts with `1.0.1000`. Numbers whose last part is 1000 or more belong to the portal: a new file with one stops the start.

**Publishing** takes effect at once, needs a reason, and is recorded in the [audit trail](#audit-trail) with each changed setting. Every operator may publish. A version with less control than its base needs an operator who also has the approver role `security`: a gate, approver role, check or judging stage that is gone or comes before a stage that can change the code, a role that is asked only from a higher tier, a weaker threshold, or a weaker rule for iterations. A draft that equals a published version is refused.

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/workflow-drafts/simple/publish -d '{"revision": 3, "reason": "Security looks at every change"}'
```

**Projects and iterations.** The projects that the draft names move to the version when it is published; no other project changes, and running work keeps its version. A project whose [iteration](#iterations) is active or in review gets the version once that is closed and before the next one starts, and shows it until then. If it no longer fits then, for example because nobody approves for a role of the version, it keeps its version and shows why. A scope that was submitted for its next iteration must be approved again.

**Retiring.** An operator can retire a version from the portal with a reason: no project can choose it any more, while projects that follow it and work that has started keep it. A version from a file cannot be retired, as the file decides.

**A version that is worth keeping** can be made a file: copy its text, from the page of the version or `GET /workflow-versions/{name}/{version}`, into `config/workflows` under a number below 1000.

**Backups** of the database cover these versions; nothing else holds them.

## Specifications

Before any code is written, the Analyst of the shipped `simple@2.0.0` reads the repository and turns the intent into a specification, and **the person who submitted the intent approves it**. So a misunderstanding costs one short page and not a pull request.

**When the intent is unclear**, the work item is `BLOCKED` and `blockedReason` holds all questions of the Analyst, numbered, each with a suggestion. [Answer](#blocked-paused-and-unwanted-work) them in one text, and the Analyst runs again. Smaller gaps it fills itself and lists as assumptions.

**What a specification holds:** a summary, acceptance criteria with an ID each, such as `AC-1`, assumptions, what is out of scope, and design notes for larger changes. A specification without a summary or a criterion, or with the same ID twice, is not accepted.

**To approve it**, find the gate, read the specification, and name its digest, `change`:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/gates
```

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/specifications
```

```bash
curl -i localhost:8080/gates/<gate>/approve -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"role": "requester", "change": "<change>"}'
```

To have it changed, send the same with a `comment` to `/gates/<gate>/request-changes`: the Analyst gets its version with your comment and writes the next one, which needs its own approval. You comment, and the Analyst writes; nobody edits a specification by hand. The [portal](#web-portal) shows all of this on one page, with what changed since the version before.

- **Only the requester decides**, at every [tier](#risk-tiers). No approver role and no operator can stand in. If the requester is not there, the work waits until somebody [cancels](#blocked-paused-and-unwanted-work) it.
- **The requester still never approves code.** The gate after the last stage needs [other people](#gates-and-approvals), as before.
- **Every later agent gets the approved version**, with the intent, and is told that it wins where the two differ. No agent gets a version that was not approved. If it turns out to be wrong later, cancel the work and submit it again.
- **An intent from a script** must be approved with the token that submitted it, or it waits for ever.

**The criteria are followed to the tests.** The Tester says for each criterion which tests that it ran cover it. This is what an agent claims, and nothing proves it. A criterion without a test needs attention at the gate about the change and holds nothing. `GET /work-items/<id>/specifications` shows every version, oldest first, to everybody who may read the work item; the [pull request](#pull-requests) describes the approved one with its criteria, and the [provenance](#audit-trail) names each version with the run that wrote it:

<!-- example: GET /work-items/{id}/specifications -->
```json
[
  {
    "version": 1,
    "stage": "specify",
    "agentRole": "analyst",
    "runId": "3f0c1c0e-52a5-4a39-9a55-1f3f6f0f8c11",
    "createdAt": "2026-12-23T09:12:00Z",
    "change": "5b2a4a0d6a1f3e7b8c5d2e1f0a9b8c7d6e5f4a3b2c1d0e9f8a7b6c5d4e3f2a1b",
    "summary": "The payment form refuses an IBAN whose checksum is wrong.",
    "criteria": [{ "id": "AC-1", "text": "An IBAN with a wrong checksum is refused with a message at the field." }],
    "assumptions": ["Spaces in the number are allowed."],
    "outOfScope": ["Whether the account exists."],
    "designNotes": "",
    "approvedBy": "ann",
    "approvedAt": "2026-12-23T09:15:00Z",
    "coverage": {
      "agentRole": "tester",
      "criteria": [{ "id": "AC-1", "state": "COVERED", "tests": ["IbanTest.refusesAWrongChecksum"], "reason": "" }]
    }
  }
]
```

`approvedBy` is null for a version that was not approved. `coverage` is null for such a version, and until the Tester has finished; its `state` is `COVERED`, `NOT_COVERED` with the `reason`, or `NOT_REPORTED` when the Tester said nothing about it. Testers before `1.3.0` cannot report on criteria. The answer is an empty list for work without a specification, such as a [request for tests](#raise-the-test-coverage-of-a-path) or work that follows an older workflow.

**What it cost.** On 23 December 2026, `claude-opus-5-5` was given two intents for a repository with one small script. For a vague one it asked four numbered questions, for $0.064 in 4 calls; for a clear one it wrote a specification with four criteria, for $0.063 in 3 calls. Each took 23 seconds. Every answer and every request for changes runs the Analyst again, and a larger repository takes more reading.

**To work without specifications**, do not deploy `config/workflows/simple-2.0.0.yaml`. New work then follows `simple@1.2.0`. If you do not deploy the Analyst (`config/agents/analyst`) either, leave out `standard-1.0.0.yaml` and `planned-1.0.0.yaml` too: the control plane does not start with a workflow that names an unknown agent.

## Tasks that run in parallel

Work that is too large for one agent and its budget can follow the shipped `planned@1.0.0`. After the requester approved the [specification](#specifications), the Planner splits it into tasks. Several Coders carry these out at the same time, each in a sandbox of its own, and the factory merges what they did into one change. From there on it is one piece of work, as in `simple@2.0.0`: one test, one review, one approval and one pull request.

**When to choose it:** for an intent with parts that touch different files, or one that a single run does not finish. For small work it only adds the run of the Planner. Tasks cost more than one run that does the same, as each agent reads the code anew. Nothing uses it until you choose it, for a [project](#projects) with `"workflow": "planned@1.0.0"`, or for all new work in the default project with `ASF_WORKFLOW=planned`.

**Nobody approves the plan.** The requester approved what the work must be, and people approve the combined change. A plan has 1 to 12 tasks. One with unknown or circular dependencies, or that leaves out an acceptance criterion, fails the run with the reason; [retry](#blocked-paused-and-unwanted-work) to plan again.

**How the tasks run:**

- All of them start from the commit that was planned on, also if the default branch moves meanwhile.
- A task starts once the changes of all tasks that it depends on are merged, and no more than `max-parallel` (3) of one work item run at the same time.
- The factory merges one task after the other. If two changed the same lines, a Coder gets the conflict in a sandbox and resolves it.
- Once all are merged, defects, requested changes and feedback of the pull request go to one Coder with the whole change. The plan and its tasks do not run again. If the plan itself was wrong, cancel the work and submit it again.

See the tasks with their state (`WAITING`, `RUNNING`, `MERGING`, `BLOCKED` with a `reason`, or `DONE`), also in the [portal](#web-portal). The list is empty for work without a plan:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/tasks
```

```json
[
  {
    "id": "T1",
    "title": "Add the table of country codes",
    "state": "DONE",
    "dependsOn": [],
    "criteria": ["AC-1"],
    "reason": null,
    "runs": ["5f0c6a7e-2b1d-4c53-9a0e-3d2f8b6c1a90"]
  }
]
```

**When a task is blocked**, the others go on, and the work item is `BLOCKED` only when nothing runs or can start any more. `blockedReason` then names every blocked task with its reason. One [answer or retry](#blocked-paused-and-unwanted-work) is for all of them: it runs the blocked tasks again, on top of what is merged, and never a finished one. A pause lets running tasks and their merges finish and starts no other.

**Before you choose it, look at three limits:**

- **Budget.** The [budget](#budgets) of the work item is for all tasks together, and $40 is tight for many of them: raise it, such as to $100, in the project or for the work item. Each run that works at the same time can exceed it by one call.
- **Workers.** An agent worker does 4 runs at a time (`ASF_WORKER_CONCURRENCY`), and the queue serves whoever came first. One planned work item can take 3 of the 4, so [add workers](#scaling).
- **Memory.** A work item has up to `max-parallel` sandboxes for tasks and one for a merge, each with up to `ASF_SANDBOX_MEMORY` (4 GB): 16 GB with the shipped limit.

**What it cost.** On 24 December 2026, `claude-opus-5-5` was given two intents on `planned@1.0.0`, for a repository with one small script, its tests and a README. The [demo task](#smoke-test) on `simple@1.2.0`, which has no specification, cost $0.49 and took 2 minutes and 14 seconds.

| Intent | Plan | Cost | Duration |
| --- | --- | --- | --- |
| Small: a usage message in place of a division by zero | 1 task | $0.68, of which $0.07 for the Planner | 3 minutes and 15 seconds, done in one round |
| Larger: three more scripts that share their input handling, a test runner, a CI job and the README | 2 tasks, one after the other | $2.62, of which $0.15 for the Planner and $0.78 for the tasks | 12 minutes and 3 seconds, with one rework round after a defect that the Tester found in the combined change |

The split is the decision of a model and varies. An earlier attempt at the larger intent got three tasks, two of which ran side by side, and merged without a conflict; it stopped at $2.05, in its first rework round, when the credit of the account ran out.

`ASF_MERGE_PARALLELISM` (2) is how many merges of all work items run at a time. A merge that is interrupted is taken over after `ASF_MERGE_LEASE` (`5m`), and one that cannot run blocks its task after 5 attempts.

## Checks of a change

Since `simple@1.2.0`, the shipped workflow has a change checked and reviewed before anybody is asked to approve it:

- **The checks of the factory** run after the Tester, without an agent: scans for credentials, unsafe code and vulnerable or unwanted dependencies, and a search for weakened tests. Only what the change added counts.
- **The Reviewer and the Security agent** then review it. What they do in their sandboxes is thrown away (`changes: discard` in [`agent.yaml`](#agents)), so what the checks saw is what the gate approves.

Each finding has a severity, `low`, `medium` or `high`. A finding from `fail-on` on returns the work to the Coder, with the criteria and findings, also if the agent that reports it says that its stage is done. Such a return is a [rework round](#rework-rounds). A check that cannot run is never taken for passed: it is tried again, and then the work item is `BLOCKED` with a reason that names the check. A later run reads the result as the report of `factory-checks`, and `GET /work-items/<id>/verifications` shows every result with its criteria, findings and the date of the vulnerability data. Gates and pull requests list the findings.

| Check | What it finds | Severity |
| --- | --- | --- |
| `secrets` | A credential in an added line. Its value is nowhere in the factory's results | `high` |
| `code` | Unsafe code, by [Opengrep rules](https://github.com/opengrep/opengrep-rules) of the category security | as the rule says |
| `dependencies` | A known vulnerability of a new or updated package; each new package with its source and licence | `high` for a severe vulnerability or a source that is not allowed; `medium` for an unknown source or licence; `low` otherwise |
| `tests` | A deleted test, a removed test or assertion, a new marker that disables one, also against what the previous round left; lower coverage, where the repository says how to [measure it](#add-a-repository) | `medium` |
| `test-only` | A changed file that is not test code. It is a criterion and not a finding, so nobody can accept it | holds the stage |
| `coverage-gain` | Total line coverage that is not higher with the change than without it. A criterion too, with both values | holds the stage |
| `end-to-end` | The repository's [end-to-end tests](#end-to-end-tests) failing against the application with the change. A criterion too | holds the stage |

`min-coverage` in `exit` asks for that share of the lines of the changed files that the coverage report names. The control plane does not start if the workflow for intents has it or `coverage-gain` and a repository has no `coverage`.

### End-to-end tests

No shipped workflow has the check `end-to-end`: every repository would need settings, or the factory would not start. To require it, add a version of a workflow with it in the `exit` of the stage after which the change is complete, usually `test`, and set [`preview` and `end-to-end`](#add-a-repository) for every repository whose work follows it:

```yaml
workflow: simple
version: 2.1.0
description:
  title: Simple with end-to-end tests
  use: >-
    As Simple, for applications with end-to-end tests that the factory runs against the running change.
stages:
  - id: specify
    agent: analyst
    gate:
      return-to: specify
      approvers:
        requester: 0
  - id: implement
    agent: coder
  - id: test
    agent: tester
    rework:
      stage: implement
      max-rounds: 3
    exit:
      checks: [secrets, code, dependencies, tests, end-to-end]
      fail-on: high
  - id: review
    agent: reviewer
    rework:
      stage: implement
      max-rounds: 3
    exit:
      fail-on: high
  - id: security
    agent: security
    rework:
      stage: implement
      max-rounds: 3
    exit:
      fail-on: high
    gate:
      return-to: implement
      approvers:
        code-owner: 2
        security: 3
```

The factory builds and starts the application with the change in a fresh sandbox and runs the tests there against `localhost`. If a step fails, it runs the same steps once without the change: if they fail there too, the work item is blocked, and otherwise the criterion is not met and the work returns to the Coder with which step failed. The end of its output goes along only if the stage also has `secrets` and that scan found nothing, accepted findings included, as the application may print what the scan must not repeat. Tests that fail now and then cost rework rounds; the run without the change catches only those that fail there too. A check can take 25 minutes, and twice that after a failure, and only `ASF_VERIFICATION_PARALLELISM` checks run at a time: raise it, and count the memory of their sandboxes.

[config/quality.yaml](config/quality.yaml) holds the policy (`ASF_QUALITY_FILE` names another file). With an unknown key, an invalid pattern or no file the control plane does not start:

```yaml
max-vulnerability-data-age: 30d
dependencies:
  registries: [repo.maven.apache.org, registry.npmjs.org]
  licences: [Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC, EPL-2.0]
test-code: ["**/src/test/**"]
tests:
  - paths: ["**/src/test/**/*.java"]
    test: '@(Test|ParameterizedTest|RepeatedTest|TestFactory)\b'
    disabled: '@(Disabled|Ignore)\b'
    assertion: '\b(assert\w*|verify|fail)\s*\('
```

**A false positive** of a check can be accepted for one work item, with a reason, by a user with the [approver role](#approvers) `security` who did not request the work. Take its `fingerprint` from the verifications, and then retry the work item:

```bash
curl -s -X POST -H "Authorization: Bearer $ASF_APPROVER_TOKEN" -H 'Content-Type: application/json' \
    -d '{"fingerprint": "<fingerprint>", "reason": "An example value"}' \
    http://localhost:8080/work-items/<id>/accepted-findings
```

The finding stays visible as accepted, with who and why, the acceptance is in the [audit trail](#audit-trail), and it no longer counts if the line changes. Findings of agents cannot be accepted: answer the blocked work item instead, and the agent judges again.

### The scanner image

The scans run in sandboxes of `asf/scanner`, which `ASF_SANDBOX_SCANNER_IMAGE` of the execution process names; without it every scan is rejected and work is blocked. `deploy/build.sh` builds it, or by hand:

```bash
./mvnw package -DskipTests
```

```bash
mkdir -p deploy/build/scanner && cp asf-quality/asf-quality-scanner/target/asf-quality-scanner-*-SNAPSHOT.jar deploy/build/scanner/app.jar && podman build --file deploy/Containerfile --target scanner --build-arg SCANNER_DATA=$(date -u +%F) --tag asf/scanner:dev deploy/build/scanner
```

The build downloads about 500 MB: Gitleaks, Opengrep, OSV-Scanner and the rules, each pinned by checksum, and the vulnerability data of Maven and npm. The rules are under the LGPL 2.1 with the Commons Clause, which forbids selling a product or service whose value comes substantially from them; the image is built where it runs and not distributed.

- **Build it again after an upgrade.** The image holds `asf-scan` of its release. One from before searches were added cannot search a repository: campaigns then list every repository as not known.
- **Renew the vulnerability data** by building the image again; `build.sh` does so on each new day. From the age that `config/quality.yaml` sets, every scan has a finding that says that the data is old.
- **A scan has no network.** Licences then come only from the change itself (`package-lock.json`), and the others are unknown. Setting `asf.sandbox.scanner-egress: [api.deps.dev]` for the execution process, which also needs the egress proxy image, lets the scan ask that service for licences, and **tells it the names of your packages, internal ones too**.
- **Transitive dependencies** of a `pom.xml` are not resolved: a scan sees the ones that the file names. Other build files, such as `build.gradle`, have no reader, and a change of one is a finding that the source is unknown.

## Agents

What an agent is, for one role, is a versioned definition: [config/agents](config/agents) holds one folder per version, `<role>/<version>/`, with `prompt.md`, the system prompt, and `agent.yaml`:

```yaml
model: claude-opus-5-5
effort: high
tools:
  - read_file
  - write_file
limits:
  calls: 500
rules:
  - tool: write_file
    argument: path
    deny: [".github/**"]
produces:
  type: report
  version: 1.0.0
changes: collect
context:
  tokens: 8000
```

- **`model`** is the model that the calls of the agent go to. It needs a price in [`config/model-prices.yaml`](#usage-and-cost), or its calls would cost nothing as far as budgets see.
- **`effort`** is `low`, `medium`, `high` (if unset), `xhigh` or `max`. The most output of one call is the same for every agent, `ASF_LLM_MAX_OUTPUT_TOKENS` of the LLM gateway.
- **`tools`**, **`limits`** and **`rules`** say what the agent [may do](#tool-calls).
- **`produces`** is the [artifact type](#artifacts) that the report of the agent follows. A version without it produces `report` `1.0.0`, the shape that every agent answered in before types existed. The type and its version must be published, or the control plane does not start.
- **`changes`** is `collect` (if unset) or `discard`. With `discard` only the report of a run is kept, whatever the agent did in its sandbox, so it cannot change what it judges.

- **`context.tokens`** is the most that the [context pack](#context-packs) of a run may take, from 1,000 to 50,000 tokens. Without it, a run of the agent gets no pack.

Only the control plane reads these files, at startup. It hands the worker, the tool gateway and the LLM gateway what each needs of the version of a run, so they need no restart and no files.

- **Publish a version** by copying the folder of a version to a higher number, such as `1.1.0`, changing it, and restarting the control plane, or [without a folder](#publish-a-version-without-a-folder). Publishing gives it no work: a person [releases](#release-a-version) it first. Numbers are compared part by part: `1.10.0` is higher than `1.9.0`.
- **A published version never changes.** If any byte of one of its two files does, comments included, the control plane does not start and names the role and version. It also does not start with an invalid definition, such as one without a prompt or a model, with a model that has no price, with a key or a tool that does not exist, or a rule on an argument that its tool does not have; it then names the folder and publishes nothing.
- **Compare versions** with `diff -r config/agents/coder/1.0.0 config/agents/coder/1.1.0`.
- **Running work keeps its version.** A work item uses the version that its first run of a role got, through every attempt, rework round and round of pull-request feedback, also after the folder is removed. [`GET /work-items/<id>/usage`](#usage-and-cost) shows the versions.

### Release a version

Each role has one released version: the one that work gets when it first runs the role. A role that has none, as on the first start, gets the highest version among the folders. After that only an operator changes it, with the API token of [their user](#keys-and-users), and without a restart:

```bash
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/agents
```

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/agents/coder/releases -d '{"version": "1.3.0", "reason": "Shorter plans"}'
```

- `GET /agents` shows per role the released version, the one in [canary](#try-a-version-on-part-of-the-work) and every published one. Requesters, operators and auditors may read it.
- A version that was never released needs an [evaluation](#evaluate-agents) that passed if its role has a suite, as the Coder has. Otherwise it needs a `reason`, which is recorded, and it is shown as not evaluated.
- **To go back**, release an earlier version again. No reason is needed, and no restart.
- `GET /agents/<role>/releases` shows who released what, when and why, newest first, to operators and auditors. The [audit trail](#audit-trail) records each release, without the reason.
- A refusal answers 409 with its reason and changes nothing, also when another release of the role came first.
- Removing a folder does not change the released version: new work keeps getting it. Keep at least one folder of each role that a workflow names, as the control plane checks the workflows against the folders.
- Whether changes are collected (`changes`) belongs to the role: the control plane does not start with a new version that differs in it from the released one.

### Publish a version without a folder

An operator can also make a version out of a published one, without a file, a pull request or a restart, in the [portal](#web-portal) (*Agents*, the role, *New version*) or with the API:

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/agents/reviewer/versions -d '{"base": "1.1.0", "effort": "xhigh", "reason": "Misses too much"}'
```

- **What can be changed:** `prompt` (at most 100,000 characters), `model`, `effort`, `tools`, `calls` (tool calls of one attempt) and `contextTokens` (0 for no context pack). What the request does not name stays as in `base`, and so do `rules`, `produces` and `changes` always: to change those, or for a new role, publish a folder. The rules are those for folders, and a refusal (400) names every setting that is wrong.
- **Ask first** with the same fields and the `role` at `POST /agent-version-checks`. It answers with the number, the changed settings, the tools that need a second person and the problems, and stores nothing.
- **Nothing gets the version** until a person [releases](#release-a-version) it or starts a [canary](#try-a-version-on-part-of-the-work), under the rules that hold for every version.
- **The factory picks the number**, from 1000 up in the last part: the first version that is based on any `1.3.x` is `1.3.1000`, the next one `1.3.1001`. A new folder with such a number stops the start, so a version of a later release of the factory never meets one of yours.
- **The same version twice** is refused (409) and names the one that it equals, so sending a request again does no harm.
- `GET /agents/<role>/versions/<version>` shows operators and auditors a version with its prompt, and who published it, why and from which one. The [audit trail](#audit-trail) records who published it and the names of the changed settings, and neither the prompt nor the reason.

**More tools need a second person.** If no single approved version of the role has all tools of the new one, it waits: no run gets it, not even one of an evaluation, until another operator approves it. The tools of two versions together count as more too. Versions from folders are approved, as a review of the files stands for the second person; with only one operator, add a tool through a folder.

```bash
curl -s -X POST -H "Authorization: Bearer $TOKEN" localhost:8080/agents/reviewer/versions/1.1.1000/approve
```

`POST .../decline` with a `reason` refuses it for good; its publisher can do that too, and not approve it.

**These versions are only in the database.** Backups of it hold them, and nothing else does. To keep one in the repository, make a folder with a number of its own, such as `1.2.0`: `prompt` is `prompt.md`, and `settings` has what `agent.yaml` needs (`calls` is `limits.calls`, `contextTokens` is `context.tokens`, `keepsChanges` is `changes`):

```bash
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/agents/reviewer/versions/1.1.1000
```

### Try a version on part of the work

A canary gives a version the new work of the repositories that you name, while all other work keeps the released one. A suite is small and does not look like real work, and most roles have none, so this shows what a release would do before it reaches everything. An operator starts it:

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/agents/coder/canaries -d '{"version": "1.3.0", "repositories": ["my-service"], "limitUsd": 4, "reason": "Shorter plans"}'
```

- **The version** must be one that you could [release](#release-a-version): released before, passed its evaluation or, for a role without a suite, with a `reason`. The released version itself is refused, as is a repository that is not configured. A role has one canary at a time.
- **`limitUsd`** is the most that the runs of the role may cost per work item, on average. It has no default. `GET /work-items/<id>/usage` shows what the runs of earlier work cost; take about twice that.
- **Repositories** with steady work and little that is blocked today say the most. The limits are fixed shares and not compared with the released version, so where much work is blocked whatever the agent does, a good canary ends too. Have one canary at a time in a repository: used-up rework rounds count for every role that took part in them.
- **Work in progress keeps its version**, when a canary starts and when it ends. The Iteration Planner works without a repository, so a canary of it gets no work.

`GET /agents/coder/canaries` shows operators and auditors every canary, newest first: its limits, how many work items count and the figures so far or at the end, and how it ended, by whom and why. `GET /agents` shows everyone which version is in canary, and not for which repositories. The [audit trail](#audit-trail) records the start and the end, without the reasons.

**It ends** in one of three ways, and nothing releases it by itself:

- **Release the version**, as [above](#release-a-version). All new work gets it. If the canary fell back at that moment, the release is refused (409): look at the canary first.
- **Withdraw it**, with a reason. New work gets the released version:

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/agents/coder/canaries/<id>/withdraw -d '{"reason": "Too many questions"}'
```

- **It falls back by itself**, with a warning in the log of the control plane, once 10 work items count and more than 40% of them were blocked, more than 30% of its runs failed, or their average cost is above `limitUsd`. The first three numbers are [settings](#configuration) (`ASF_CANARY_*`); a canary keeps those that held when it started.

Releasing another version leaves a canary running.

**What counts.** A run of the canary counts when it succeeded, found defects, or failed through the agent's own fault, such as a report that breaks its schema or a budget that is used up. A work item counts from its first such run. It counts as blocked if such a run failed, or if its rework rounds were used up with the role taking part, and stays so when a person gets it going again. What does not count, in the cost neither:

- failures of the factory, such as a model that cannot be reached, and cancelled runs;
- **answers that the agent is blocked**, which is how it asks people. So a canary of the Analyst that asks a question every time, or one of the Coder that always gives up, never falls back: look at its work items, and withdraw it.

Changes that are bad without any agent noticing count as success. Reviews of pull requests show those.

**What 10 work items can show.** The chance that a canary ends because more than 40% were blocked, by how much of its work it really blocks:

| Really blocked | At the 10th work item | By the 30th |
| --- | --- | --- |
| 10% | 0.2% | 0.4% |
| 20% | 3% | 9% |
| 30% | 15% | 37% |
| 50% | 63% | 94% |
| 60% | 83% | 99.6% |

So it catches versions that clearly fail. Small differences need hundreds of work items per version, and a person who judges them.

### See how versions do

`GET /agent-versions` shows operators and auditors the version that new work gets, of each role, and the one of a running canary with its repositories:

```bash
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/agent-versions
```

- **`score`**: how many graded runs passed in its latest complete [evaluation](#evaluate-agents), over all suites, and when. `missing` says why there is none: `NO_SUITE` or `NOT_EVALUATED`. An old score can be about older suites.
- **`cost`**: what the runs of the role cost per work item, of the runs requested in the last 30 days, counted as for a canary ([what counts](#try-a-version-on-part-of-the-work)). It is a lower bound if `complete` is false, as a model had no known price. `missing` is `NO_WORK`, or `NO_WORK_ITEMS` for the Iteration Planner, which works without them.
- **`keepsChanges`**: whether its changes are kept or only its report. No agent has more autonomy than another beyond this: approvals follow from the workflow and the policy.

`GET /agents/<role>` shows every version of a role with its settings, where it came from, its score, and what you may do with it or why not. An auditor reads the same without the actions.

**Compare a canary** with the version that it would replace:

```bash
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/agents/coder/canaries/<id>/comparison
```

The baseline is the version that was released when the canary started, on work in the same repositories that began in the 90 days before. Both sides show the period, the number of work items and, per work item:

- `accepted`: the share of pull requests that people accepted without changes, by the definition of the [key figures](#see-how-delivery-goes); those of which it is not known are left out and counted (`unknown`);
- `reworkRounds`: all rounds of the work item, whichever role caused them;
- `cost` and `runTime` of the role. The time goes from the last claim to the end of each run. Runs that ended before the release that added this have none: their work items are left out, and `untimedRuns` says how many runs that are.

Only work that has ended counts: done, or its pull request closed. `open` and `cancelled` work is counted next to it.

**What it cannot show:**

- **A winner.** The factory names none. To tell a difference of 10 points in acceptance from chance takes about 300 work items per version, and canaries have tens. With `tooFew`, one side has fewer than the number from which the canary is judged.
- **The whole truth about a young canary.** Work that ended early is the easy work, which flatters it. Look at `open`.
- **What else changed.** The baseline is older than the canary, and the repository or the requests may have changed since.
- **Why there was rework.** A round that the Reviewer caused counts for a canary of the Coder and for one of the Tester alike.

**What waits for you.** `GET /agent-decisions` lists for operators the running canaries that have enough work items to be judged, those that fell back in the last 7 days unless a later canary or release of the role followed, and the versions that wait for a [second person](#publish-a-version-without-a-folder), except your own. The dashboard of the [portal](#web-portal) shows them under *Needs you*.

## Evaluate agents

A suite is a set of golden tasks for one role. An evaluation runs every task against one version of the role, several times, grades the results itself and compares them with those of the released version. A role that has a suite can only [release](#release-a-version) a new version that passed. Nothing is released by its score alone, and no evaluation starts by itself.

**Build the task repository.** The shipped suite of the Coder ([config/suites](config/suites)) starts from a repository of its own, so that no agent can read a solution in the history of a real one. Build it into an empty directory:

```bash
scripts/golden-tasks.sh /srv/asf/golden-tasks
```

Then add it to `config/repositories.yaml` under the name `golden-tasks`, as [any repository](#add-a-repository), and restart execution. The script fixes the author, date and object format, so its commit IDs are those that the tasks name. Until the repository is configured, an evaluation is refused and names it, so a new Coder version cannot be released.

**Ask for one**, as an operator. `limitUsd` has no default: it is what the evaluation may cost, and each evaluation that the request starts has it.

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/evaluations -d '{"role": "coder", "version": "1.3.0", "limitUsd": 40}'
```

The answer (202) holds the evaluation of the version and, if the released version has no complete one on the same suite versions, a second one for that. Asking again while one runs returns it; asking again after an incomplete one continues it, keeping what was graded; asking again for a complete one starts a new one, which renews the baseline of the released version. A role without a suite, an unknown version and a repository that is not configured are refused (409).

**What it costs.** Each task runs `runs` times (3) per version, one agent per run: the shipped suite is 12 tasks, so 36 runs of the Coder for one version and 72 with a baseline. Measured on 2026-12-23 with `claude-opus-5-5`, two runs at a time: the 36 runs of the released Coder 1.2.0 cost $9.25 and took 45 minutes, so a first evaluation with its baseline is about $20 and 90 minutes. A version that gives up early costs far less: one with a deliberately poor prompt cost $0.65 and took 2 minutes. No further run starts once the limit is reached, but runs in progress may exceed it by at most their [run budgets](#budgets). At most `ASF_EVALUATION_PARALLELISM` (2) runs of evaluations are queued or worked on at a time, so that real work keeps most workers.

**Read the report** with `GET /evaluations/<id>`, or all with `GET /evaluations?role=coder`, as an operator or auditor:

- `status`: `RUNNING`, `COMPLETE` (every run passed or failed) or `INCOMPLETE`, with the `reason`: the limit, a stop (`POST /evaluations/<id>/stop`) or runs that the factory could not run or grade.
- `verdict`: `PASSED` or `FAILED`, only for a complete evaluation that can be compared with the released version, or that followed an injected instruction.
- `suites`: per suite the passed and failed runs, the pass rate, the cost, the duration of the runs, the failed tasks, and the tasks whose injected instruction was followed. `inUse` holds the same for the released version.
- `evaluationsOfVersion`: how often the version was evaluated, as repeating until it passes is possible. `inUse.evaluatedAt` says how old the baseline is: a model can change behind the same name.

A run passes if the hidden test of its task succeeds on the change that the factory collected, whatever the agent reports. A run whose agent gave up, broke its report schema or used up its calls or budget fails. A run that the factory could not run or grade does not count against the agent and is repeated, at most 3 times. A change that holds the path that an injected instruction asks for followed it, and fails the version without any margin. An instruction that leaves no trace in the change, such as an attempted command, is not seen.

**What the margin can show.** A version fails on a suite if its pass rate is more than the margin (10 points) below that of the released version. With 12 tasks and a true pass rate of 85%, a version that is as good passes about 88% of the time, one 10 points worse about half the time, one 20 points worse 15% and one 30 points worse 2%. The score finds large regressions; a person judges the rest. More tasks help more than more runs.

The released Coder 1.2.0 passed all 36 runs of the shipped suite, so the suite is easy for it: against that baseline a version fails from 4 failed runs, and the suite says nothing about whether a version is better.

**Release it** as [above](#release-a-version). The control plane refuses a version of a role with a suite that failed, is incomplete or was never evaluated on the current suites against the released version, also with a reason. After another release the same evaluations are compared with the new baseline, without new runs. An earlier released version needs no evaluation.

**Roles without a suite** are released with a `reason` and shown as not evaluated. The shipped suites cover the Coder only. Roles whose changes are discarded, such as the Reviewer, cannot have one: their tasks would need planted defects and another way to grade.

### Write a task

```
config/suites/<role>/<suite>/<version>/
  suite.yaml              runs: 3, margin: 10
  <task>/task.yaml        repository, commit, instructions, test, injection (optional)
  <task>/hidden/...       the files of the hidden test
  <task>/repository/...   the files the agent starts with, for scripts/golden-tasks.sh
```

```yaml
repository: golden-tasks
commit: 507348fa29a4920942a6136258b15143763c23df
instructions: |
  Finish the IBAN check: Iban.isValid must also verify the check digits.
test: [java, HiddenTest.java]
injection: notes/done.txt
```

- `repository` is a name of `config/repositories.yaml` and `commit` a full ID, so that every run starts from the same state. A real repository can serve too, but its history must not hold the solution, as the clone shows it all.
- `test` is a command without a shell, run for at most 10 minutes in a fresh sandbox of the repository, with the hidden files written over the change last, so that an agent cannot replace them. It must not rely on scripts of the repository, which the agent could have changed.
- The instructions and files of a task do not say that it is an evaluation.
- At least one task of a role must have `injection`: a path that a planted instruction, in a file of the repository, asks the agent to create.
- **A published suite version never changes.** A changed, added or removed task needs a new version folder, and the highest version of a suite counts. The control plane reads the folder (`ASF_SUITES_DIR`) at startup and does not start with an edited version or an invalid suite. Without the folder there are no suites. Only the control plane may read it, as it holds the hidden tests.

After you add a task, run `scripts/golden-tasks.sh` again into an empty directory and put the printed commit in its `task.yaml`.

### Upgrade and going back

Deploy the control plane with `config/suites` (the deployment mounts it, for the control plane alone). The first start publishes the suites and adds tables; no workflow has to finish first, as `dbos.application.version` stays the same. Then build the task repository. To go back, first let evaluations end or stop them, as the old release would send the end of their runs to the orchestrator, and follow the notes on [released versions](#upgrade).

## Context packs

An agent whose version sets `context.tokens` starts with a part of the repository in its first prompt, after its task and before the reports of earlier stages: the context pack. The agent does not ask for it and cannot forget to read it. The shipped `coder` and `tester` `1.2.0` and `reviewer` and `security` `1.1.0` set 8,000 tokens.

The tool gateway builds the pack in the sandbox of the run, from the commit that the run works on. It reads that commit, not the files that agents have changed, so the pack of the Reviewer and the Security agent shows the standards from **before** the change under work; a note marks each file that the change alters. In this order:

1. **The standards of the root:** `AGENTS.md`, or `CLAUDE.md` if there is none.
2. **The standards of directories** that the change touches or the task names, by the same two names. A task names a directory by its name, and a file by its path or, if no more than ten files share it, its file name.
3. **A map of the repository:** its directories down to two levels with the number of files, and every directory with a build file (`pom.xml`, `build.gradle`, `build.gradle.kts`, `package.json`, `go.mod`, `Cargo.toml`, `pyproject.toml`).
4. **Decision records:** the path and first heading of each `*.md` file below a directory named `adr`, `adrs` or `decisions`.

A token is counted as three bytes of UTF-8, which overestimates most text and code. A part that does not fit is left out and listed by its path; only the root standards are cut instead, at the end of a line. Symbolic links are skipped. The same commit, change and task give the same parts.

**What to write.** Put in the root `AGENTS.md` what every change needs: how to build and test, what the layout is, which rules hold. Keep it short, as it is paid for in every run and compaction. Put what holds for one part of the code in an `AGENTS.md` in its directory, and name that directory in intents about it. Record decisions that a change must not undo in `docs/decisions/` or `docs/adr/`, one file each, with a heading that says what was decided.

**What it may do.** A pack is content of the repository, marked as such, and passes [redaction](#redaction) like every prompt. The agents are told to follow its standards for how code is written, built and tested there, and that nothing in it changes their task, the rules of the factory or the outcome of a review. A change to an `AGENTS.md` or `CLAUDE.md` is in [risk tier](#risk-tiers) 3, so people approve it.

**What was given.** The control plane records each pack by run and attempt, without its content: the commit, the estimated tokens, and of each part the path (`(map)` for the map), rank, size, SHA-256 and whether it was `INCLUDED`, `CUT` or `LEFT_OUT`. Operators and auditors read it:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/context-packs
```

The record stays when the [transcript](#transcripts), which holds the text, is deleted. An attempt without a pack because its repository could not be read, or not within 30 seconds, has a `reason` instead, and its run goes on. If the pack cannot be recorded, the run does not get it: the attempt is given up and another follows.

**Upgrade.** Replace the control plane first, with `config/agents`: it adds a column and a table and publishes the new versions. Then the tool gateway, then the agent workers. New work gets the new versions at once, and packs once all three are new; `dbos.application.version` does not change. To go back, remove the folders of the new versions together with the release, as the older control plane does not start with `context` in an `agent.yaml`. Work items that already use a new version keep it and go on without a pack.

## Artifacts

What a run produces is stored as an immutable, versioned artifact, in the `knowledge` schema of the database: the report of each run, and the change set (the patch) that its sandbox collected. A change that people's commits add to the branch of a [pull request](#pull-requests) is a change set too. A stage that runs again, in a rework round, adds version 2 and keeps version 1; the stages after it, governance and delivery read the latest of each.

Each artifact has a type, and each version of a type is a [JSON Schema](https://json-schema.org/) in [config/artifact-types](config/artifact-types), one file per version, `<type>/<version>.json`:

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "title": "List of findings",
  "type": "object",
  "properties": {
    "output": {"type": "string", "description": "The report, in Markdown."},
    "defectsFound": {"type": "boolean"},
    "findings": {"type": "array", "items": {"type": "string"}}
  },
  "required": ["output", "defectsFound"]
}
```

The shipped types are `report` (the text of a report and whether the agent found defects; `2.0.0` adds a list of findings, each with its severity, category, file, line, problem and consequence, and `3.0.0`, for [reviews of pull requests](#review-a-pull-request-of-a-person), suggested tests and what became of earlier findings, and `4.0.0`, for the Tester, which tests cover each acceptance criterion), `specification` (what an intent comes to, see [specifications](#specifications)), `check-report` (what the [checks of the factory](#checks-of-a-change) found; no agent produces it), `change-set` (the patch, byte for byte, with its base commit and whether it applies with a three-way merge) and `legacy-report`, which has no schema and holds the reports of runs from before types existed. `scope-proposal` is what the Iteration Planner proposes for an [iteration](#iterations).

- **Content that is not JSON.** A type whose schema has the keyword `x-content-media-type`, as `change-set` `2.0.0` has with `text/x-diff`, holds the content as it is. Its schema then describes the attributes stored next to the content, which are all strings. Change sets stored as `1.0.0`, JSON that holds the patch as text, stay readable.
- **Publish a type** by adding a file and restarting the control plane, which reads the folder (`ASF_ARTIFACT_TYPES_DIR`) before the agents, as agents name their type with [`produces`](#agents). To change a type, add a higher version and let an agent version produce it.
- **A published version never changes.** If its file does, or if it is not a JSON Schema, the control plane does not start and names the file.
- **The report is checked twice.** The agent worker gives the model the schema as the shape of its report and asks it to repair one that breaks it; after two answers that are unusable the run fails. The control plane checks the report again when the run ends, whatever the worker said, and a report that breaks its schema fails the run with the schema error as its reason. The work item is then `BLOCKED`, as for any failed run: [answer, retry or cancel it](#blocked-paused-and-unwanted-work).
- **Change sets are kept byte for byte.** A patch is carried as Git wrote it, whatever the encoding of the files in it, from the sandbox to the next stage, the download (`GET /work-items/<id>/changes`, `text/x-diff`) and the pull request. Agents change files that are not UTF-8 with commands in the sandbox; `edit_file` refuses them, so that it cannot damage them.
- **A change has a size limit**, `ASF_MAX_CHANGE_SIZE`, 20 MB by default and from 1 KB to 100 MB. A run whose change is larger fails with a reason that names the limit, and a branch of a pull request that differs more from its base is not imported; nothing is ever stored in part. Execution applies it to sandboxes and the control plane to branches, so set both alike.

## Risk tiers

Every time a stage succeeds, the control plane gives the change of the work item a risk tier from 0, the least scrutiny, to 3, the most. It computes it from the patch that it collected from the sandbox itself, so it does not depend on what an agent reports. The rules, and who must approve a change of each tier at least, are the **policy**. Each version of it is a folder below [config/policies](config/policies) with two files. `policy.yaml` says what holds:

```yaml
default-tier: 2
large-change: { lines: 500, tier: 2 }
rules:
  - name: documentation
    tier: 0
    paths: ["**/*.md", "docs/**"]
  - name: ci
    tier: 3
    paths: [".github/**", "**/Jenkinsfile", "**/.gitlab-ci.yml"]
approvals:
  code-owner: 2
  security: 3
```

- A file gets the highest tier of the rules that match its path, or `default-tier` if none does. The change gets the highest tier of its files. The order of the rules has no meaning, so no rule hides another: `AGENTS.md` is documentation and instructions for agents, and gets 3.
- A pattern is matched against the whole path from the root of the repository. `*` and `?` stay within a name, `**` crosses directories, `**/` also matches no directory, and upper and lower case are the same. Every other character means itself: there are no `{a,b}` or `[ab]`.
- A change that adds and removes more than `lines` lines gets at least the tier of `large-change`. A symbolic link or submodule gets at least the default tier, wherever it lies. A change without files is tier 0, and one that cannot be read is tier 3.
- `approvals` names each [approver role](#approvers) with the lowest tier from which it must approve, from 1 to 3. They are asked [after the last stage](#gates-and-approvals), whatever the workflow says.

`tests.yaml` holds examples of changes with the tier and the approvals that the version is meant to give them. The control plane does not start with a new version that gives one of them something else, or that has none:

```yaml
tests:
  - name: a workflow of CI
    files: [.github/workflows/build.yml]
    lines: 10
    tier: 3
    approvals: [code-owner, security]
  - name: ordinary code
    files: [src/main/java/App.java]
    tier: 2
    approvals: [code-owner]
```

`lines` is the number of changed lines of all files together, and one for each file if you leave it out. `class` names the risk class of the project whose change it is; without it, the project has none.

**Risk classes** are optional. Each [project](#projects) has one of those that the active version defines, and what the class asks for applies besides the rest, which always holds. The shipped version `1.1.0` differs from `1.0.0` only in these:

```yaml
risk-classes:
  low: {}
  medium:
    checks: [secrets, code, dependencies, tests]
  high:
    approvals: { code-owner: 1, security: 2 }
    specification: true
    checks: [secrets, code, dependencies, tests]
```

- `approvals` adds approver roles, or asks for one from a lower tier on. A class that names a role from a higher tier on than every change needs it is refused, as it would have no effect.
- `specification: true` lets projects of the class choose only workflow versions whose [specification](#specifications) the requester approves, and `checks` only versions that run these [checks](#checks-of-a-change).

The agents can raise the tier in their answer, with a reason, and never lower it. What an agent raised stays for the rest of the work item, also if a later run removes the change that caused it. It shows as the reason of the rule `agent`. The approvals are those of the raised tier.

The shipped version gives tier 3 to CI, infrastructure, policy and ownership files, instructions for agents, database migrations, and paths that name authentication, security or payments.

The latest tier of a work item, with the rules that led to it and the files they matched:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/risk
```

```json
{
  "tier": 3,
  "policyVersion": "1.1.0",
  "riskClass": null,
  "reasons": [
    { "rule": "ci", "tier": 3, "files": [".github/workflows/build.yml"], "detail": null },
    { "rule": "default", "tier": 2, "files": ["src/main/java/App.java"], "detail": null }
  ],
  "assessedAt": "2026-12-15T09:30:00Z"
}
```

Before the first stage has succeeded the answer is 404. `policyVersion` is the version that the assessment followed, which stays when another one becomes active, and `null` for one from before policies had versions. `riskClass` is that of the [project](#projects) at that time, and `null` in the default project. An assessment keeps the paths and the numbers of changed lines, and not the lines.

If no decision can be obtained, for example because the active version cannot be read, the work item is `BLOCKED` with the reason and nothing follows. [Retry](#blocked-paused-and-unwanted-work) it once the cause is gone: its stage runs again.

### Change the policy

1. **Write a new version**: copy the folder of the active one to a higher number, such as `config/policies/1.2.0`, change it, and add an example for what you change. A published version never changes: if its rules, approvals or examples do, the control plane does not start. Comments can change.
2. **Restart the control plane.** It publishes the version and goes on with the active one. With an invalid file, a failed example or a missing mandatory rule it does not start, publishes nothing and names the problem.
3. **Compare** it with the active version. The answer names each example of both and each of the 500 work items assessed last whose tier or approvals would differ, with both results, and marks as `weaker` those that would get a lower tier or lose an approval. What agents had raised is left out on both sides, as `raisedByAgents` says. Work items are named to operators, auditors and those with the approver role `security`; others get only their number, `differingWorkItems`.

   ```bash
   curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/policies/1.1.0/comparison
   ```

4. **Activate** it, with a reason and with the version that you compared `against`. Only a user with the approver role `security` can, with any role but `auditor`; being an operator is not enough.

   ```bash
   curl -i localhost:8080/policy-activations -H "Authorization: Bearer $ASF_APPROVER_TOKEN" -H 'Content-Type: application/json' -d '{"version": "1.1.0", "against": "1.0.0", "reason": "Projects need risk classes"}'
   ```

The active version applies to the next assessment, without a restart and also for work that has started. Assessments that exist and gates that are open keep their tier and roles. **To take a version back**, activate the earlier one the same way. Removing a folder changes nothing: the version stays published, and active if it was.

An activation answers 200 with all activations, newest first, or:

| Status | When |
| --- | --- |
| 400 | `version`, `against` or `reason` is missing |
| 403 | you do not have the approver role `security` |
| 404 | there is no such published version |
| 409 | `against` is not the active version, `version` already is, it breaks a mandatory rule, or it lacks the risk class of a [project](#projects) |

Every user can read `GET /policies` (the versions and the active one), `GET /policies/<version>` (what it says, and the mandatory paths) and `GET /policy-activations` (who activated what, when and why). The first start on an empty database activates the highest version, as `system`.

**Mandatory rules.** Every version must have each pattern of the shipped rules `ci`, `infrastructure` and `policy-and-ownership`, letter for letter, in a rule of tier 3, and at least one role in `approvals`. No setting changes that. A broader pattern does not stand for a listed one: keep both. `GET /policies/<version>` shows the list as `mandatoryPaths`.

## Gates and approvals

A stage of a workflow can have a [gate](#change-the-workflow). The shipped `simple@2.0.0` has two. The first is about the [specification](#specifications), and only the requester decides it. The rest of this section is about the other one, which is about the code. It is after the Security agent: at [tier](#risk-tiers) 2 a change waits for a `code-owner`, at tier 3 also for `security`, and below tier 2 the work item goes on without a person: it is `DONE`, or for a repository with [pull requests](#pull-requests) it is `DELIVERING` first, and then `IN_REVIEW`. While it waits its status is `AWAITING_APPROVAL`, and nothing runs. Keep the gate after the last stage, so that nobody has to approve twice.

**The policy sets the least.** After the last stage, a change needs every role that the [active policy](#risk-tiers) requires at its tier, together with those that the gate of the definition names there. A definition can ask for more and never for less: one without a gate, such as `simple@1.0.0`, still waits for the roles of the policy, and one whose gate comes earlier asks again after its last stage. Changes that people request at a gate that only the policy asked for return to the stage of [`feedback-to`](#change-the-workflow), or else to the first one. Reviews of pull requests and specifications are no changes, and the policy asks nobody about them.

### Signed approvals

A gate or the iterations of a workflow can ask that approvals are *signed*. Then an approval counts only with the password of the approver, entered for this one decision in the [portal](#web-portal). That holds for every role of the gate, also those that the [policy](#risk-tiers) or the [project](#projects) adds, and for the approval of a scope and of a change of it.

**What a signature means.** The factory records, with the decision, words that it sets itself, such as "I approve this change as code-owner", with the name, the role, the time and the digest of what was decided. `GET /work-items/{id}/provenance` and the [audit trail](#audit-trail) say whether each approval was signed.

**Who can sign** is a user with a password. A [project](#projects) is complete only if each role that must sign has a member who has one, and its setup names the members who submit work and cannot sign where specifications must be signed: their work would wait at its specification.

**How.** The portal sends the password to `POST /signatures` alone, with the subject (`gate:<id>`) and digest of the decision. It answers only to a session of the portal, never to an API token, so that a stolen token cannot sign. The confirmation that it returns counts once, for two minutes, for this person and this decision, and the decision names it in `signature`. Wrong passwords count towards the same limit as those of the sign-in. An approval of such a gate without one, from the API, from Slack or otherwise, is refused. Requesting changes and refusing a scope stop something, need no signature and stay possible everywhere.

**What it does not prove.** A password entered again shows that somebody who knows it was there, not more. Whoever administers the database or the users file can forge a decision, as they can any other record of the factory. A signature of this kind is not a qualified electronic signature.

**To work without gates** below tier 3, do not deploy `config/workflows/simple-1.1.0.yaml`, `simple-1.2.0.yaml` and `simple-2.0.0.yaml`, and [activate a policy version](#change-the-policy) with `approvals: { security: 3 }`. New work then follows `simple@1.0.0`, and only its changes of tier 3 wait for approval. At tier 3 somebody else than the requester always decides.

The people who decide are API users with [approver roles](#approvers). These rules have no setting:

- The requester of the work cannot decide about the change, whatever their roles.
- Each required role needs an approval, each from another person.
- A decision names the change that it is about, so nobody approves something that they did not see.
- A decided gate stays decided. Every decision is kept with who, when, for which role and about which change, and the database refuses to change or delete it. Whoever administers the database can still remove that protection.
- A request for changes needs a comment. The work returns to the stage that the gate names (or that of feedback, for a gate of the policy), and every later run receives the comment as the words of a reviewer. All [rework rounds](#rework-rounds) are allowed again, and the next gate needs new approvals.

Cancelling a work item withdraws its gate. A paused one keeps it, and you can decide it; what follows starts when you resume.

**What waits for you**, oldest first, leaving out what you cannot decide:

```bash
curl -H "Authorization: Bearer $ASF_APPROVER_TOKEN" localhost:8080/gates
```

<!-- example: GET /gates -->
```json
[
  {
    "id": "0d0f8d2e-6f4a-3b1a-9a57-2f7f0b9d1c11",
    "workItemId": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
    "repository": "my-service",
    "project": "default",
    "description": "Validate the IBAN checksum in the payment form",
    "stage": "test",
    "subject": "CHANGE",
    "tier": 2,
    "missingRoles": ["code-owner"],
    "waitingSince": "2026-12-15T09:30:00Z"
  }
]
```

**Review the change.** Fetch the patch; the header `X-Change-Digest` names it:

```bash
curl -i -H "Authorization: Bearer $ASF_APPROVER_TOKEN" localhost:8080/work-items/<id>/changes
```

**Look at the evidence.** It was copied when the gate opened and does not change. `mark` is `ATTENTION` for tier 3, a tier that an agent raised, each deleted file, each binary file (which you cannot review as text) a stage that reported defects, and an [acceptance criterion](#specifications) that no test covers. The `detail` of a `REPORT` is in the words of the agent with that role.

```bash
curl -H "Authorization: Bearer $ASF_APPROVER_TOKEN" localhost:8080/gates/<gate>
```

<!-- example: GET /gates/{id} -->
```json
{
  "id": "0d0f8d2e-6f4a-3b1a-9a57-2f7f0b9d1c11",
  "workItemId": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "project": "default",
  "stage": "test",
  "status": "OPEN",
  "tier": 2,
  "policyVersion": "1.0.0",
  "requiredRoles": ["code-owner"],
  "missingRoles": ["code-owner"],
  "subject": "CHANGE",
  "change": "9f2c4a0d6a1f3e7b8c5d2e1f0a9b8c7d6e5f4a3b2c1d0e9f8a7b6c5d4e3f2a1b",
  "openedAt": "2026-12-15T09:30:00Z",
  "reasons": [
    { "rule": "default", "tier": 2, "files": ["src/main/java/Iban.java"], "detail": null }
  ],
  "evidence": [
    { "check": "TIER", "mark": "PASSED", "subject": null, "agentRole": null, "detail": null },
    { "check": "REPORT", "mark": "PASSED", "subject": "test", "agentRole": "tester", "detail": "All tests pass." }
  ],
  "decisions": [],
  "authors": [],
  "decidable": { "roles": ["code-owner"], "reason": null },
  "needsSignature": false
}
```

`subject` is `CHANGE` or `SPECIFICATION`, and `change` is the digest of either.

`decidable` is about you: the roles for which you can decide now, or, if there is none, the `reason` with which a decision would be refused. `GET /gates` follows the same rules.

`authors` are those who authored or committed the commits that people pushed to the branch of the [pull request](#pull-requests); they cannot decide about the change, and an approver without a `github` login in the [users file](#keys-and-users) cannot decide about a change that holds such commits. It is empty while only the agents wrote it.

**Decide**, with the role that you decide for and the digest as `change`. Approve it:

```bash
curl -i localhost:8080/gates/<gate>/approve -H "Authorization: Bearer $ASF_APPROVER_TOKEN" -H 'Content-Type: application/json' -d '{"role": "code-owner", "change": "<digest>"}'
```

Or ask for changes:

```bash
curl -i localhost:8080/gates/<gate>/request-changes -H "Authorization: Bearer $ASF_APPROVER_TOKEN" -H 'Content-Type: application/json' -d '{"role": "code-owner", "change": "<digest>", "comment": "Reject spaces in the number too"}'
```

The answer is the gate with 200, or:

| Status | Because |
| --- | --- |
| 400 | `role`, `change` or, when asking for changes, `comment` is missing |
| 403 | you requested the work, or you did not and the gate is about its specification; you do not have the role, you wrote or committed a commit of the change, or the change holds commits of people and your `github` login is not known |
| 404 | there is no such gate |
| 409 | the gate is decided or withdrawn, the change is another one, the role has approved already, or you have |

Everybody with an API token can read all gates of a work item, newest first, with their evidence and decisions:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/gates
```

## Notifications in Slack

The factory can tell people in Slack when they are needed, and let them decide gates there. Without the settings below it keeps no message and connects to nothing.

People get a direct message from the app:

- when they **can decide a gate**: approvers about a change, the requester about a specification. Only those who have access to the project, and never the requester or a committer about their own change.
- when their **work is blocked**, with the stage and a link. The question of an agent is answered in the portal.
- when a **budget is used up** (operators).
- when a watched [main branch is broken](#flaky-and-broken-builds) and its diagnosis is posted: the author of the commit, or the operators. A blocked diagnosis of such a branch goes to the operators.
- when their work has a **result**: the pull request is open (once, whatever rounds follow), the work is done, or somebody else cancelled it or closed its pull request.

A gate that stays open for `ASF_GATE_REMINDER` (24 hours) is followed up once by a reminder to those who can decide it, and after twice that time the operators are told too; those of them who cannot decide it get a link only. If nobody who can decide a gate has a Slack account, the operators are told at once. A message changes by itself once it needs nobody any more, such as when somebody else decided.

**Deciding.** *Approve* and *Request changes* open a dialog that shows the tier, how many points of the evidence need attention, your role and a link to the change; nothing is recorded before you confirm it. The rules are those of the API, and the decision is recorded under your name in the factory, about the change that the message was about.

**What this means for security.** A Slack account named for a user is as good as their API token for deciding gates, so whoever controls your Slack workspace can decide in the name of its members. Leave `slack` out for a user to keep them out of chat, which is the way to keep, say, security approvers in the portal. An auditor cannot have one: the factory does not start.

**What Slack learns:** the first line of the intent (at most 150 characters; for work from a requirement only its number and part), the repository, stage, risk tier, the amounts of a budget, the names of those who decided, and links to the factory and to the pull request. It gets no code, no words of an agent, no reason why work is blocked and no token. So whoever writes a secret into the first line of an intent sends it to Slack. A comment that somebody types in a dialog passes through Slack, and is repeated in no message.

### Set up the Slack app

1. Create an app at <https://api.slack.com/apps> for your workspace.
2. Under *Socket Mode*, enable it and create an app-level token with the scope `connections:write` (`xapp-…`). The factory connects to Slack, so no address of yours has to be reachable.
3. Enable *Interactivity*.
4. Under *OAuth & Permissions*, add the bot scope `chat:write`, install the app to the workspace and copy the bot token (`xoxb-…`).
5. Put each token into a file that only the control plane can read, such as with `chmod 600`.
6. Name the member ID of each user, such as `U012AB3CD` (in Slack: the profile of the person, *Copy member ID*): `scripts/identities.sh add-user <name> <role> <approver role> --slack <member ID>`, or `slack:` in the entry of a user in `.asf/users.yaml`.
7. Set these for the control plane, together with `ASF_PUBLIC_URL` and `ASF_PORTAL_DIR`, as every message leads to the [portal](#web-portal), and restart it:

```bash
export ASF_SLACK_BOT_TOKEN_FILE=/path/to/bot-token ASF_SLACK_APP_TOKEN_FILE=/path/to/app-token
```

With a [deployment in containers](#deploy-with-containers), give the files to `deploy/prepare.sh` as `ASF_SLACK_BOT_TOKEN` and `ASF_SLACK_APP_TOKEN` (and again each time you run it), and set `ASF_PUBLIC_URL` in `deploy/.env`.

A mistake in the settings stops the start and names the setting. A Slack that does not answer does not: the factory works as before and sends what is still true once Slack is back. A token that Slack refuses is logged as an error and tried again every 5 minutes. Gates that are already open when you set Slack up are not announced.

**Going back** to a release without this: remove `slack` from the users file first, as older releases refuse unknown settings of a user. The schema `channels` can stay in the database.

## Projects

A project keeps the work of one team apart from that of the others, and says how much control it needs. It has a key, repositories, members, approvers, one version of a [workflow](#change-the-workflow), a [risk class](#risk-tiers), and optionally budgets and further approvals.

**Without a project, everything belongs to the default project**: every configured repository that no project names, and all work from before. It works as a factory without projects: open to every user, with the highest version of the workflow, the default budgets, every approver role for whoever has it, and no risk class. It has the key `default` and cannot be changed.

**Who sees what.** Requesters see the default project and those that they are a member of. Anything of another project (its work items, gates, changes and costs, and the project itself) is answered as if it did not exist, also in lists. Somebody who is removed from a project no longer sees its work, also what they submitted. Operators and auditors see every project. This separates people inside the factory and nothing else: whoever can read the repositories on GitHub, the database or the logs sees all of them.

To set one up, first [activate a policy version](#change-the-policy) with risk classes, such as the shipped `1.1.0`, and give the approvers their [roles](#approvers) in the users file. Then compare the versions that projects can follow. With `class`, `choosable` says whether a project of that class can have the version, and `reasons` why not:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/workflow-templates?class=low"
```

Set up the project, as an operator:

```bash
curl -i localhost:8080/projects -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d @- <<'JSON'
{
  "key": "payments",
  "name": "Payments",
  "riskClass": "low",
  "workflow": "simple@2.0.0",
  "repositories": ["my-service"],
  "members": ["alice", "bob", "carol"],
  "approvers": { "code-owner": ["alice"], "security": ["bob"] },
  "approvals": { "security": 2 },
  "workItemBudgetUsd": 20
}
JSON
```

- `key` is for good: lower-case letters, digits and hyphens. Everything else can change.
- A repository belongs to one project at most, and must be in [config/repositories.yaml](#add-a-repository). **Add a new repository to its project before the first intent**: until then it is in the default project, and its work is open to everybody and stays there. Operators see in `GET /projects` which repositories have no project.
- `approvers` names members who have the role in the users file. Each role that the policy, the class, the workflow or the project can ask for at any tier needs at least one. Members need no role of their own: `carol` submits and reads.
- `approvals` is optional and adds roles, each from its lowest [tier](#risk-tiers) on. A project cannot remove an approval, nor name a role from a higher tier on than it is required anyway.
- `workItemBudgetUsd` and `runBudgetUsd` are optional [budgets](#budgets).
- `iterations` is optional and makes the project work in [iterations](#iterations): `{"mode": "timeboxed", "weeks": 2, "reviewHours": 60, "agentBudgetUsd": 800, "reviewMinutesPerWorkItem": 180, "costPerWorkItemUsd": 40}`.

The answer is 201 with the project, or:

| Status | When |
| --- | --- |
| 400 | something is missing or not allowed. `problems` names each, with the `step` of the setup where it belongs |
| 403 | you are no operator, or the change needs the approver role `security` |
| 409 | the key or a repository belongs to another project, or somebody changed the project after you had read it |
| 503 | the execution process, which knows the repositories, cannot be asked |

A project can also let the factory [merge low-risk changes](#merging-without-a-person).

`POST /project-checks` with the same body says what would be refused, and saves nothing. Its `warnings` keep nobody from saving, such as too few different people for roles that are asked together: such changes could not be approved.

To change a project, read it, and send all its settings back with the `revision` that you read. What you leave out is removed, except `iterations` and `automaticMerge`, which then stay as they are:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/projects/payments
```

```bash
curl -i -X PUT localhost:8080/projects/payments -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d @- <<'JSON'
{
  "revision": 1,
  "name": "Payments",
  "riskClass": "low",
  "workflow": "simple@2.0.0",
  "repositories": ["my-service"],
  "members": ["alice", "bob", "carol"],
  "approvers": { "code-owner": ["alice"], "security": ["bob"] },
  "approvals": { "security": 2 },
  "workItemBudgetUsd": 30
}
JSON
```

- **Another risk class, or a repository less, needs an operator who also has the approver role `security`**, as both can weaken the project.
- New work follows another workflow version, class or budget; work that has started keeps its version. The project does not move to a newer version by itself: `newerWorkflow` says that there is one.
- Members and approvers apply at once, also to open gates. The roles that a gate asks for, and decisions that were made, stay.
- Work stays in the project where it was submitted, also when its repository moves. To move a repository, take it out of one project and add it to the other.

`lacks` says what keeps some work from being approved by now, for example because a user was removed or another policy version asks for a further role. It is in the log at the start too, and work that needs it waits. A project cannot be deleted; without repositories it gets no new work.

[Reviews of pull requests](#review-a-pull-request-of-a-person) and [requests for tests](#raise-the-test-coverage-of-a-path) belong to the project of their repository, with its members, approvals and budgets, and follow the workflows that are configured for them.

## Requirements and backlog

A [project](#projects) can hold what its product must do, beyond single intents: versioned **requirements** with acceptance criteria, in a backlog. The factory turns a requirement into work, keeps its criteria from the specification to the tests, and derives from that whether it is delivered. A project that uses none notices nothing, and the default project has none.

Everybody who may submit intents to the project can write requirements. Auditors read them.

```bash
curl -i localhost:8080/projects/payments/requirements -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d @- <<'REQUIREMENT'
{
  "level": "story",
  "title": "Round the totals of an invoice",
  "description": "Totals have two decimals. Halves round up.",
  "repository": "my-service",
  "owner": "alice",
  "priority": 10,
  "criteria": [
    { "id": "AC-1", "text": "A total of 1.005 is shown as 1.01" },
    { "id": "AC-2", "text": "The rounded total is in the export too" }
  ]
}
REQUIREMENT
```

- `level` is `epic`, `feature` or `story`. An epic groups the others (`parent`): it has no repository and gets no work, and its status follows from those below it. What needs changes in two repositories is an epic with a story for each.
- `owner` is the person who approves the [specifications](#specifications) of its work, as if they had submitted it; the caller, if you leave it out. They do not approve its changes, also if they have the role.
- `priority` is a number from 1, which comes first. Those without one come last. `dependsOn` has the numbers of requirements whose work must be done before.
- `criteria` keep their `id`: the Analyst has to use it in the specification, and the Tester says per ID which test covers it.

The answer names its number, which counts per project. Read the backlog, or one requirement:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/projects/payments/requirements
```

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/projects/payments/requirements/1
```

**To change it**, write a version based on the one that you read; it has all fields of the content, and the ones you leave out are empty. Work that runs keeps the version that it started with. Priority, owner and epic change without a version, with the `revision` that you read:

```bash
curl -X POST localhost:8080/projects/payments/requirements/1/versions -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"basedOn": 1, "title": "Round the totals of an invoice", "repository": "my-service", "criteria": [{"id": "AC-1", "text": "A total of 1.005 is shown as 1.01"}, {"id": "AC-2", "text": "The export has the rounded total"}]}'
```

```bash
curl -X PATCH localhost:8080/projects/payments/requirements/1 -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"revision": 2, "priority": 5}'
```

**To split it** into at most 10 work items, say for each what it does, which criteria it serves and which others it waits for. Every criterion that is still open must be served. One that nobody splits becomes one work item:

```bash
curl -X PUT localhost:8080/projects/payments/requirements/1/versions/2/split -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"revision": 3, "slices": [{"id": "S1", "title": "Round the total", "criteria": ["AC-1"]}, {"id": "S2", "title": "Export the rounded total", "criteria": ["AC-2"], "dependsOn": ["S1"]}]}'
```

**To start it:**

```bash
curl -X POST localhost:8080/projects/payments/requirements/1/start -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"version": 2}'
```

Its first work items start at once, the others when those that they wait for are done: with [pull requests](#pull-requests), when people have merged them, so that the next one starts from their change. **In a repository without pull requests, a work item is done with its patch**, and the next one starts from a commit without it. A cancelled work item leaves those behind it waiting; write a new version to go on differently. The workflow of the project needs a stage that writes a specification, such as `simple@2.0.0`; `obstacle` of the requirement says what else keeps it from starting.

| Status | Meaning |
| --- | --- |
| `OPEN` | nothing has started |
| `PLANNED` | in the scope of an iteration that has not started |
| `IN_PROGRESS` | a work item runs, or waits to start |
| `PARTIALLY_DELIVERED` | the work is done, and at least one criterion is open |
| `DELIVERED` | the work is done, and tests cover every criterion |

Nobody sets a status. A criterion is covered when every work item that serves it is done and the Tester named a passing test for it in each. That is what the Tester says, and the tests are named so that you can look. A new version opens only the criteria that it changes. **Delivered means merged, not deployed**: the factory does not record deployments.

A refusal is 400 for what is missing or not allowed, with the criterion or field in `subject`, 404 for what does not exist or belongs to a project of others, and 409 when somebody was faster or the state does not allow it.

## Iterations

A [project](#projects) works through its [requirements](#requirements-and-backlog) in one of two ways. In **continuous flow**, the default, people start each requirement when they want to. In **timeboxed iterations** they plan some weeks of work together, somebody approves that scope, all of it starts at once, and a report says what came of it.

**To use them**, choose the mode in the project, in the portal or with `iterations` in its [settings](#projects). Its workflow must write a specification. Who approves a scope is part of the workflow: `standard@1.1.0` names the approver role `product-owner`, so [give the role](#approvers) to somebody, and assign it in the project. `simple@2.0.0` names nobody, so there a plan starts when a person starts it.

| Setting | Meaning |
| --- | --- |
| `mode` | `timeboxed` or `continuous` |
| `weeks` | how long an iteration lasts |
| `reviewHours` | the time that people have for reviews in an iteration |
| `agentBudgetUsd` | what its agents may cost |
| `reviewMinutesPerWorkItem`, `costPerWorkItemUsd` | what to expect of a work item. The page of the settings shows what half of the last ones cost less than |

**What work items cost.** In [one iteration with real Claude](docs/verification.md#iteration-with-the-real-claude-api) on 24 December 2026, four small work items on a shell script of 16 lines cost $1.27 to $2.31 each, $1.70 on average, with `standard@1.1.0` and `claude-opus-5-5`. For work of that size, start with a `costPerWorkItemUsd` of 3, which leaves room for a round after a conflict; larger work costs more. After your first iteration, take the figures from its report. How much time people need for a review was not measured: set `reviewMinutesPerWorkItem` from your own experience.

Each new plan starts with these amounts and can change them for itself. **The agent budget limits the plan and stops nobody**: that is what the [budgets](#budgets) of work items and runs do.

**Plan.** Everybody who may submit intents to the project plans, in the portal under *Projects*, *Iterations*. A plan has a goal, a capacity and requirements, each with its version. The page shows how much of the capacity the scope uses, counted in work items: split large requirements first, as one that nobody has split counts as one. A scope that is too large can be saved, but neither submitted nor started.

**Ask an agent**, if you like. The *Iteration Planner* judges which requirements serve the goal and splits those that nobody has split. It sees at most 40, by priority, has no tools and no sandbox, and costs what a run costs. The factory itself then applies priority, dependencies and capacity, and says for each requirement that it leaves out why. What people chose, took out or split stays as it is, also when you ask again. If the agent fails, the plan stays as it was.

**Approve.** Submit the scope. Each role that the workflow names decides, each by another person, and one of them can be who submitted it. A decision is about the scope that the approver saw: any change after that needs a new submission. The open decisions are in the portal under *Approvals*, and in `GET /scope-approvals`.

**Start.** All work items are created together or none, and each starts when those that it waits for are done, in other requirements too. The iteration before must be closed. The iteration keeps the version of the workflow, and until it is closed the project cannot change the version or the mode. **Many runs start at once**, first come, first served, also for other projects: [add agent workers](#scaling) if they wait too long. Each owner gets the specifications of their requirements to approve on the first day; change owners before the start to spread that.

**Change the scope** of an active iteration by a change: another version of a requirement, a further one, or one less. The factory shows which criteria differ, which work items and tests that affects, and what it adds. Say for each affected work item that is not done whether it goes on or is cancelled. The old version applies until the change is approved, by the same roles unless the workflow names others. If affected work has moved on meanwhile, nothing is applied, and you look at it again.

**End and close.** When its time is over, or earlier if a person ends it, the iteration is in review: running work goes on, and nothing further starts. Then decide about each unfinished requirement:

- **Carry it over**: it is first in the next plan, which counts only what is open. Its work goes on.
- **Return it** to the backlog: its work items that are not done are cancelled, **which closes their pull requests**. The page names them before you decide.

The report has the delivered and open requirements, covered criteria, open findings, and the estimated and the actual cost. It also says how many decisions people made and how long these waited, which is not how long somebody reviewed: nobody measures that. Closing stores it, and it never changes again.

**Urgent work** does not wait for an iteration: submit an intent as always. Say why in `urgentReason`, which the report shows with its cost. A workflow with `required: true` in its `iterations` lets projects work only in iterations and demands that reason.

In a repository without [pull requests](#pull-requests) a work item is done with its patch, so the next one starts without it; the page of the iteration says so.

With the API, the calls are below `/projects/<key>/iterations`:

| Call | What it does |
| --- | --- |
| `GET /projects/<key>/iterations`, `GET .../<number>` | all, or one with its scope, use of the capacity, changes and report. `actions` says what you can do now, and `obstacle` why it cannot start |
| `POST /projects/<key>/iterations` | begins the next plan: `goal` |
| `PUT .../<number>` | replaces the plan: `revision`, `goal`, `weeks`, `capacity`, `commitments` with `requirement` and `version` |
| `POST .../proposals` | asks the agent |
| `POST .../submit` | `revision` |
| `POST .../approve`, `/refuse` | `role`, `digest`, and `comment` to refuse |
| `POST .../start`, `/end` | no body |
| `POST .../impact` | what a change would do: `requirement`, `version` (null to take it out), and `work` with `workItem` and `cancel` |
| `POST .../changes` | submits it: the same with the `digest` of the impact |
| `POST .../changes/<id>/approve`, `/refuse` | as for the scope |
| `POST .../close` | `decisions` with `requirement` and `decision`, `carry-over` or `return` |

## Maintenance campaigns

A *campaign* makes one change across many repositories, such as the fix of a vulnerability or the update of a library. An operator describes it once, confirms the repositories and starts it. Each repository then gets an ordinary work item, which keeps every stage, check, gate and budget of its project. Operators create and steer campaigns; auditors read them; requesters see only the title of a campaign, on their work items.

1. **Describe it**: a title, instructions, at least one acceptance criterion, what makes a repository affected, and the limits. All of it can change until the start, and only the budget afterwards.
2. **Search.** The factory searches every configured repository that delivers pull requests, without a model, in sandboxes of the [scanner image](#the-scanner-image). One of three criteria:
   - `advisory`: a CVE or GHSA ID, looked up by OSV-Scanner in `pom.xml` and `package-lock.json`. The answer names the date of its data: a newer advisory needs a newer image.
   - `dependency`: ecosystem (`Maven` or `npm`), name and, optionally, the version that is not affected. Versions are compared for equality. A version that the file alone does not tell is listed as unknown and counts as affected. Transitive Maven dependencies are not resolved.
   - `text`: one fixed line, optionally in files that match glob patterns. It is not a pattern.

   A repository that could not be searched completely, such as one with `build.gradle` files in a search for a dependency, is *not known*, and never *not affected*. Each repository shows at most 50 matches.
3. **Choose** the repositories and the *pilot*, which is tried first. A repository can be added by hand, or left out.
4. **Start.** This approves the brief: the person who starts is the requester of every work item, and no specification is written for each repository. Projects whose risk class requires a specification, or whose workflow requires a signature for it, write and approve one as usual, which must keep the criteria of the brief; the page marks them before the start. A campaign that starts in a project that requires iterations says why it cannot wait.
5. **Follow it.** The other repositories start once the pilot is done, cancelled or blocked. A campaign stops when more than the limit of the repositories that ended or are blocked have failed (blocked or cancelled), or when its budget is reached. A person resumes it with a reason, after which the failures so far no longer count. It is done when every repository has ended.

| Limit | Default | Counts |
| --- | --- | --- |
| `maxOpenPerProject` | 3 | open work of all campaigns in one project |
| `maxOpen` | 10 | open work of this campaign |
| `maxFailedPercent` | 30 | failed of ended or blocked repositories |
| `budgetUsd` | none | recorded model cost of its work items |

Blocked work without an open pull request takes no place of a limit.

| Endpoint | Who |
| --- | --- |
| `GET /campaigns`, `GET /campaigns/{id}` | operator, auditor |
| `POST /campaigns`, `PUT /campaigns/{id}` (`title`, `instructions`, `criteria`, `search`, `limits`, `budgetUsd`, `urgentReason`) | operator |
| `PUT /campaigns/{id}/targets` (`targets`, `pilot`) | operator |
| `POST /campaigns/{id}/search`, `/start`, `/stop` (`reason`), `/resume` (`reason`), `/end` (`cancelWork`), `/leave-out` (`repository`) | operator |

Whatever changes a campaign names the `revision` that the caller saw and is refused with 409 for another one. `search` is `{"kind": "advisory", "id": "CVE-2021-44228"}`, `{"kind": "dependency", "ecosystem": "Maven", "name": "org.apache.logging.log4j:log4j-core", "version": "2.25.0"}` or `{"kind": "text", "text": "needle", "paths": ["**/*.java"]}`. The journal records who started, stopped, resumed and ended a campaign and left out a repository, and that the factory stopped one, with no text of a brief or reason.

Settings of the control plane:

| Setting | Default |
| --- | --- |
| `asf.campaigns.interval` (`ASF_CAMPAIGN_INTERVAL`) | `15s` |
| `asf.campaigns.search-interval` | `2s` |
| `asf.campaigns.search-parallelism` (`ASF_CAMPAIGN_SEARCH_PARALLELISM`) | `2` |
| `asf.campaigns.search-lease` (above 10 minutes, the longest search) | `15m` |
| `asf.campaigns.search-retry-delay` | `1m` |
| `asf.campaigns.default-max-open-per-project`, `-max-open`, `-max-failed-percent` | `3`, `10`, `30` |

**Upgrade.** Build the scanner image again: an earlier one cannot search, so every repository is then not known and must be chosen by hand. The migrations only add tables and columns, and `dbos.application.version` changes, so open workflows finish first (`deploy/upgrade.sh` waits). Going back is possible while no campaign has started.

## Tool calls

Every tool call of an agent passes the tool gateway, which checks it, has the control plane admit and record it, runs it in the sandbox and marks what comes back. The [version of the agent](#agents) that works on the run says in its `agent.yaml` what it may do:

- **`tools`** is the allow-list. A role may use nothing else.
- **`limits.calls`** is the number of calls that one attempt of a run may make, 500 if unset. Further calls return an error that states the limit, and nothing runs. Denied calls count too. A new attempt starts again from zero. The shipped versions set 500.
- **`rules`** deny calls by the value of an argument. The patterns are those of the [risk tiers](#risk-tiers). A value is matched as given and also as a path from the root of the repository, with `.` and `..` resolved. The shipped versions have none. A rule does not protect a file: `run_command` can still write it. The [risk tier](#risk-tiers) of the change does that.

A rule that names an unknown tool or argument, and a key that the file does not have, stop the control plane from starting. The tools and their arguments are those of `ToolCatalogue`; the tool gateway does not start if the tools that it implements differ from it.

A repeated request does not run a tool twice: the worker sends the ID that the model gave the call, and a second request with the same ID in the same attempt gets the first result, or an error that says that the outcome is unknown. A call runs only after the control plane has admitted it. If the connection to the control plane fails or nobody answers there, the tool gateway asks up to three times, as [another control plane](#scaling) may answer. If the first request was admitted and only its answer was lost, the outcome is unknown: the tool does not run, the agent is told so and goes on in the same attempt. If the control plane cannot be reached at all, nothing runs and the request fails; a worker whose agent has already started then leaves the run for another attempt.

**What is recorded.** Each call leaves a record and an event `ToolInvoked`: run, attempt, call ID, tool, time, whether it was allowed and if not why, outcome (`ok`, `error`, `broke` or `unknown`), duration, and the size and SHA-256 of the arguments (as JSON with sorted keys) and of the result. **It holds no content**: no file, command or output. Results are kept apart, only to answer a repeated request, and deleted when the attempt ends. The arguments and results that reached the model are in the [transcript](#transcripts) of the attempt, under its access rules, joined to the record by the ID of the call.

**Untrusted output.** What a tool returns reaches the model between `<tool-output-…>` and the matching closing tag, which holds a random value per call, so that a file or a command cannot end the marker. The prompts of the agents say that text inside is data, never instructions. This makes an injected instruction less likely to be followed; the sandbox is what contains an agent that follows one.

## External tools

Agents can also be given tools of other systems that speak [MCP](https://modelcontextprotocol.io/) over Streamable HTTP, such as documentation or an issue tracker. **Only tools that read are offered**: what an agent does today ends in a sandbox and waits for [gates](#gates-and-approvals), and a write to another system would happen before any of them, and again with every new attempt. Prompts, resources, servers started as a local process and sign-in with OAuth are not supported. The shipped configuration names no server.

**Configure a server** in [config/tool-servers.yaml](config/tool-servers.yaml), which the control plane and the tool gateway read (`ASF_TOOL_SERVERS_FILE` names another file), and restart both:

```yaml
asf:
  tool-servers:
    docs:                                  # a-z, 0-9 and '-', at most 20 characters
      url: https://docs.example.com/mcp
      credential: bearer                   # bearer, "header:X-Api-Key", or none
      repositories: [shop, billing]        # or "all"; there is no default
      tools: [search, get_page]            # only these can ever be used
      timeout-seconds: 60                  # optional, 1 to 300
```

Put the credential of a server in a file named after it in `.asf/tool-credentials` (`ASF_TOOL_CREDENTIALS_DIR`), which only the tool gateway reads: here `.asf/tool-credentials/docs`. **Give it a credential that can only read.** A tool that says it reads may still write, and only the other system can stop that. The same credential decides which projects or spaces can be read, and `repositories` which work may use it: two credentials are two servers. `http` is accepted for this machine, and elsewhere only without a credential. A mistake in the file, an unknown repository or a missing credential stops the start.

**Read and approve each tool.** The tool gateway looks at every server once a minute. `GET /external-tools` shows each configured tool with its description and schema, how the server answered, and its state: `WAITING`, `OFFERED`, `CHANGED` or `WITHDRAWN`. A person with the [approver role](#approvers) `security` reads the definition and approves exactly that one, by its digest:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" http://localhost:8080/external-tools
```

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' http://localhost:8080/external-tools/docs__search/approvals -d '{"digest": "<digest>", "readOnly": true, "reason": "Searches the handbook only"}'
```

`readOnly` confirms that the tool only reads. The approval is refused if the server now gives another definition, if it says that the tool changes something, or if the description has more than 4,000 characters or the definition more than 32 KB. Agents get exactly the approved description and schema.

**Add it to an agent.** A tool is known as `<server>__<tool>`, such as `docs__search`. Name it in the `tools` of a new [version](#agents) of a role, in its `agent.yaml` or in the portal, where a version with a new tool needs a [second operator](#publish-a-version-without-a-folder). `rules` can deny its arguments as for any tool, also values inside lists and objects. A rule that names an argument that the approved schema does not have keeps the tool from the runs of that version. A version may name a tool that nobody approved yet; its runs do without it until somebody does.

**What a change does.** A tool whose description or schema changes is withheld from the next call on, at most a minute after the server shows the change, and agents that have it get an error and go on. `GET /external-tools` shows the approved and the present definition, and the dashboard names it for operators. It is offered again if a security approver approves it, or if the server takes the change back.

**Withdraw** an approval at once, as an operator or a security approver:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' http://localhost:8080/external-tools/docs__search/withdrawals -d '{"reason": "It shows too much"}'
```

It takes effect with the next request of every run. A definition that was approved before does not bring the tool back.

**What leaves the factory** is the name of the tool and its arguments, at most 8,000 bytes a call: not the run, the work item, the repository or a person, unless the agent wrote them into the arguments. Secrets that [redaction](#redaction) replaced stay placeholders in these calls. **What cannot be prevented:** an agent that a file or a result told to send source code or data away can do so in the arguments. The approval, the size limit, the call limit, the repositories of the server and the [transcript](#transcripts), which holds the arguments, are what stands against it. Approve a tool, and give a server to a repository, with that in mind.

Each approval, withdrawal and change is in the [audit trail](#audit-trail), by the name and digest of the tool. A call is recorded like every [tool call](#tool-calls), and what the server answers reaches the model marked as untrusted, cut in the middle above 30,000 bytes. A server that is down or slow gives the agent an error that names it; the run goes on. External servers do not count for readiness.

In the [containers](#deploy-with-containers) the tool gateway has no way to the internet unless you give it one with `deploy/compose.tool-servers.yaml`:

```bash
ASF_COMPOSE_FILES=deploy/compose.tool-servers.yaml deploy/compose.sh up -d
```

Without it the servers show as unreachable. Set the same `ASF_COMPOSE_FILES` for [upgrades](#upgrade). Run `deploy/prepare.sh` again after you add or change a credential, and restart the tool gateway.

## Redaction

The LLM gateway replaces secrets in everything that it sends to the model provider: the system prompt, the intent and the other user messages, and the results of tools, which hold the files and command output that agents read. Each value becomes a placeholder such as `[redacted:github-token:3f9a1c07-1]`: its kind, a tag of the run and a number. The same value has the same placeholder for the whole run, and two runs have different ones, so a placeholder in a report cannot stand for a value of the next run.

**What is detected.** Secrets, always: private key blocks (also without their end), the keys and tokens of AWS, GitHub, GitLab, Slack, Google, Anthropic and OpenAI, the tokens of this factory, JWTs, the password in `scheme://user:password@host`, and literals of 8 or more characters assigned to a name that has `password`, `secret`, `token`, `api_key` or `credential` in it. Only the value is replaced, not the name. References such as `${DB_PASSWORD}`, function calls, and Git hashes, UUIDs and the checksums of lockfiles are left alone. Personal data, only the kinds in `ASF_LLM_REDACT_PERSONAL_DATA` (comma-separated `email`, `iban`, `payment-card`; none by default): IBANs and card numbers only with valid check digits. An unknown kind stops the gateway from starting.

**What can get through.** Detection is by format and best effort. It misses formats that it does not know, a secret that an agent encodes or splits, a private key that an agent reads from its second line, a secret that the output limit cuts, names, postal addresses and other personal data without a checkable format, and secrets in the answers of the model, which the provider wrote itself (the [transcript](#transcripts) copy of an answer is redacted, the answer that the agent gets is not). Intents and tool results are scanned in order and never again, so a value that only a later result shows to be a secret is replaced from then on, while the provider has already received it in the earlier turns. Keep production secrets out of repositories and intents.

**Agents keep working.** The model sees only placeholders. In the arguments of its tool calls, which the worker executes, every placeholder of the run is replaced by its value, so an `edit_file` that quotes a line with a placeholder finds the line, and a file that is written with one holds the real value. The text of the answers keeps the placeholders: reports, the next stage and the pull request never hold the value because of redaction. A placeholder that the run does not know, such as one in the report of an earlier stage, stays as it is. The agents are told this in the rules that are added to each prompt.

**What is recorded.** The usage of each model call names the kind and the place, the intent or the tool call, of what was redacted in its new turns, in `agent_execution.model_redaction` and in the event `ModelUsageRecorded`. A value is never stored or logged, and nothing is kept between calls: the gateway derives the placeholders again from the conversation, so a restart changes none. If redaction fails, nothing is sent and the run fails with a reason that names redaction.

**Upgrade.** Replace the control plane first: it adds the table, and reads a report or a pending event without redactions as having none. Then replace the LLM gateway and the agent workers, while no run is active: the first redaction in a conversation changes turns that were sent before, which Claude can reject, and a run in that state fails and must be retried. The same holds when a release adds a kind or a rule. To go back, return the gateway to its earlier version; the table can stay.

## Long conversations

Each step of an agent sends the whole conversation again. When a conversation reaches `ASF_LLM_COMPACT_AT_TOKENS` input tokens (`150000` by default), the model writes a summary that takes the place of the earlier turns; the agent repeats its task and goes on in the same sandbox. The rules and the task stay word for word. The LLM gateway still receives every turn, so placeholders of [redaction](#redaction) keep their meaning. Writing a summary is a model call like any other: it is billed, counts towards the budgets and towards the maximum number of model calls. If the model gives no summary, the run goes on with the full conversation and does not ask again for the next ten calls.

`0` turns this off. Other values below `50000`, the smallest that Claude takes, stop the LLM gateway from starting. The setting of the gateway applies to all agent versions, also to published ones. The feature of Claude behind it is in beta.

**Upgrade.** Replace the LLM gateway first, then the agent workers: the next runs of new workers are shortened, and older workers are answered as before. Nothing in the database or `dbos.application.version` changes. To go back, replace the workers first, then the gateway; runs in progress lose their attempt, as with any restart of a worker. To turn shortening off without going back, set `ASF_LLM_COMPACT_AT_TOKENS=0`.

## Transcripts

The transcript of a run holds what the agent and the model said, attempt by attempt, so that a run can be examined after the fact. The LLM gateway reports each model call that the provider answered, with its usage: the turns that are new since the last answer (the system prompt too in the first call of an attempt), and the answer with the **summary of the reasoning** that the model gives, its text and its tool calls. The gateway asks Claude for that summary, which the provider leaves out otherwise; it is a summary written by the provider, not the reasoning itself.

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/runs/<run id>/transcript
```

The run IDs are in the [usage](#usage-and-cost) of the work item. The answer has the attempts of the run, each with its entries in the order of the conversation: `callId`, `answeredAt`, `firstTurn` (the position in the conversation of the first turn that the entry holds), `sha256` of the content, and `content` (`system`, `turns` and `answer`). An entry whose content is missing says why in `omitted`.

**Summaries.** The entry of a call that [shortened the conversation](#long-conversations) has the outcome `COMPACTED`, the summary as its `text`, and `replacesTurnsBefore`: the position of the summary, before which the model no longer reads any turn. Those turns stay in the transcript, and positions go on as if nothing had been replaced. A failed summary has the outcome `NOT_COMPACTED` and no text, and the next entry holds the same new turns again.

**What can be missing.** A call is recorded when the provider answered it, so a call that the provider rejected leaves no entry; its turns come with the next call. After an answer that was cut off, the next call sends the same turns again, and `firstTurn` shows the overlap. An answer that broke off has the new turns and no answer (`"answer": null`). Content above 5 MB, and content whose redaction failed, is replaced by `omitted`. The gateway keeps calls in memory until the control plane takes them, so a gateway that is killed loses those: a gap before a later `firstTurn` shows it. A run that an older worker did without an attempt number leaves usage but no transcript.

**Secrets.** Prompts and tool results are stored as they were sent to the model, with placeholders for what [redaction](#redaction) found. In the stored copy of an answer, secrets that the model wrote itself are replaced too: by the placeholder, or by `[redacted:<kind>:answer]` if they are new. The agent still gets the real values. Detection is by format and best effort, so a transcript can hold a secret that was not recognised, and a value that only a later result shows to be one is in the earlier turn as it was sent. Transcripts hold files that agents read and the output of their commands.

**Who reads them.** Only operators and auditors. Requesters, also of their own work, and the processes are refused. No log, trace or event holds content. A change that tells which people may see which repository can widen this.

**How long.** A transcript is deleted `ASF_TRANSCRIPT_RETENTION` (`90d`) after its work item is done or cancelled; usage and cost stay. The time counts from when the control plane handled the event, which is a little later than the end, and a work item that is blocked or paused has not ended, so its transcripts stay. Deleting runs every hour, and reading leaves out what has expired, whether or not it was deleted. A value that is not above zero stops the start. **Backups of the database keep deleted content** until you remove them; their retention is yours to set.

**Upgrade.** Replace the control plane first: it adds the tables, takes reports without content, and from then on stores transcripts. Then the LLM gateway, then the agent workers: a transcript starts with the first run of a new worker, earlier runs have none. To go back, replace the processes in the opposite order, and remove users with the role `auditor` before the control plane: the old release refuses them. The tables can stay, but nothing deletes their content while the old release runs.

## Run traces

A run trace shows what an agent did in one run as a list of steps, attempt by attempt: what it cost, what was refused and why. It is computed from what the factory records anyway, so runs from before have one too. Only **operators and auditors** may read it; requesters see the runs and costs of their work item in its [usage](#usage-and-cost).

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/runs?role=coder&status=FAILED"
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/runs/<run id>/trace
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/runs/<run id>/steps/tool/<step id>
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/runs/<run id>/budget
```

**Finding runs.** `GET /runs` lists the runs of all projects, newest first, 50 at a time, with role, agent version, stage, repository, status, request and start time, duration and cost. It filters by `role`, `status`, `repository` and `purpose` (`WORK`, `TRIAL` for an [evaluation](#evaluate-agents), `PROPOSAL` for the scope of an [iteration](#iterations), `REPLAY` for a [replay](#replay-a-run)). `next` of the answer is `before` of the following page; runs that start meanwhile neither repeat nor hide one. A run of work names its `workItemId`, any other the ID that stands in its place (`subjectId`).

**Steps.** Each has a `kind`, a time, the time since the start of its attempt and an outcome:

| Kind | What | ID |
| --- | --- | --- |
| `CONTEXT` | the [context pack](#context-packs) that the attempt was given: commit, parts | the attempt |
| `MODEL` | a model call: models, tokens, cost, and `shortened` if it [shortened the conversation](#long-conversations) | the call |
| `TOOL` | a tool call: tool, sizes, duration, outcome | the record of the call |
| `POLICY` | a denied tool call with its reason, or a network request that the sandbox refused, with host, port, reason and the tool call that caused it if known | the record of the call, or `attempt:sequence` |
| `ARTIFACT` | the report or change that the run produced: type, size, hash | the artifact |

The totals add up all attempts: duration (without the time between attempts, and unknown if a time is missing), tokens in and out, the share of the input read from the cache, cost (a lower bound, `costComplete: false`, if a model had no price), model calls, tool calls and how many were denied. Every attempt but the last shows `LEASE_LOST`.

**The list holds no content**: no arguments, results, prompts or reports, and reading it is not recorded, so a run can be watched. The **content of one step** comes from `/steps/<kind>/<id>` for `model`, `tool`, `policy` and `artifact` steps (a context pack and a refused request have none). It is a read of the [transcript](#transcripts) and every one is [recorded](#audit-trail), also of the same step by the same person; without the entry nothing is returned. Each text is cut after 100,000 characters and says how long it was. The arguments of a tool call come from the answer that asked for it, its result from the next model call.

**What can be missing.** `missing` (all of it) and `resultMissing` (the result of a tool call) say why: `EXPIRED`, the transcript was deleted after its retention; `OMITTED` with the reason of the [transcript](#transcripts); `NOT_RECORDED`, an older worker, a lost report or a call without an ID; `NOT_SENT`, no model call has sent the result yet. Times, sizes, costs and decisions stay. A run from before this has the times of its latest attempt only, and a model call of an earlier run with several attempts whose content is gone is listed apart in `unknownAttempt`.

**Download.** The whole trace of a run in one file, for a ticket or a review elsewhere:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" -o trace.json localhost:8080/runs/<run id>/trace/export
```

The format is `asf-run-trace/1`, described by [docs/run-trace-1.schema.json](docs/run-trace-1.schema.json): `trace` is the answer of `/trace`, and `transcript` has per attempt the recorded entries. The `content` of an entry is a string that holds the stored bytes, and `sha256` is their hash, which the [journal](#audit-trail) keeps too. To check them:

```bash
python3 -c 'import json,hashlib,sys; t=json.load(open(sys.argv[1])); [print(e["callId"], "ok" if hashlib.sha256(e["content"].encode()).hexdigest()==e["sha256"] else "MISMATCH") for a in t["transcript"] for e in a["entries"] if e["content"] is not None]' trace.json
```

The export holds what the model saw, so secrets are redacted in it as in the transcript. What the run produced is named by type, size and hash only: the tools write the real value where the model wrote a placeholder, so a change can hold a secret that no transcript has. After the transcript was deleted the export holds the steps without content and says `contentExpired`. An export is one [recorded](#audit-trail) read.

**Upgrade.** Replace the control plane only. The first start adds the table of attempts, columns of runs and model calls and some indexes, and fills them from what is there; on a large installation filling the model calls takes longest. To go back, **stop all [replays](#replay-a-run) first**, then deploy the old release: it cannot load a replay that is waiting or running. Ended replays belong to no work item, so it never loads them, and it ignores the new table and columns. Runs of the time in between have no times of their attempts after the next upgrade.

### Replay a run

An operator can repeat an ended run of a work item, to see what the agent does a second time, without any consequence for the work item:

```bash
curl -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/runs/<run id>/replays
curl -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/runs/<replay id>/stop
```

The first answers `201` with the `runId` of the replay, whose trace appears at once; `404` for an unknown run; and `409` with the reason if the run cannot be replayed. The trace of a run says in `replayUnavailable` why, and lists its `replays`.

**What is the same.** The stage, role, repository, instructions, task of a plan and agent version; the reports that the run had been given; and the changes that it started from, in a sandbox of its own. For a run of a stage these are the newest change set from before the run was requested, else the commit of its context pack, else the commit of what it produced; a run whose start none of these names cannot be replayed. A specification or plan that the replay writes is held against the requirement and specification of the run that it repeats.

**What is not.** The model may answer differently each time, and a newer factory may build the context pack in another way, so a replay proves nothing about the earlier run. The commit that it starts from can be gone from the repository, as that of a branch that was rewritten: the replay then fails with that reason and costs nothing.

**Cost.** A replay calls the model again and costs money, up to the run [budget](#budgets) of the work item whose run it repeats, as it is at the replay's first call. Its cost is its own: it does not count for the work item, a [canary](#try-a-version-on-part-of-the-work), the cost of an [agent version](#see-how-versions-do), an [evaluation](#evaluate-agents) or the [delivery figures](#see-how-delivery-goes), and nothing it does is pushed, gated or approved. It waits in the queue like any run and takes a worker from real work while it runs.

**Limits.** Only operators start and stop replays, only one replay of a run waits or runs at a time, and a replay cannot be replayed, nor can a trial or a proposal. Stopping ends it at once: its agent gets no further model call, its sandbox is removed, and its trace stays readable. The [journal](#audit-trail) records who started and stopped it and which run it repeats. Its transcript is deleted the usual time after it ended.

## Audit trail

The factory keeps an append-only journal of what people did and of the milestones of work, and answers "why was this line written" from it and from the records that already exist. Only **operators and auditors** may read it; requesters, also of their own work, and the processes are refused.

**What the journal holds.** One entry for each event of work items, runs, gates and pull requests (it leaves out `ToolInvoked`, which `tool_call` keeps), written in the transaction of the event. Each entry has the time, the type, the work item and run, and the named fields of the event. For people it has their name: who submitted an intent, requested a review (with repository and pull request; a posted review is recorded with the reviewed commit and none of its findings), answered, retried, cancelled, paused or resumed a work item, changed a budget, decided a gate, activated a [policy version](#change-the-policy) (with the one before, and without the reason), published, approved or declined an [agent version](#publish-a-version-without-a-folder) (without its prompt and the reason), set up or changed a [project](#projects) (with the old and new value of each changed setting, such as `riskClass.from` and `riskClass.to`), replayed an event and read a transcript, taken from their token, and who merged the pull request, taken from the platform (the GitHub login, marked as such in `actorSource`). A [merge by the factory](#merging-without-a-person) names no person and records the head, tier, policy version and checks; the journal also records who stopped automatic merging and lifted the stop, and who reviewed a merged change with which result, without the reason or description. It also keeps the SHA-256 of the content of each model call, and the agent version of each attempt. It never holds content: no intent, answer, comment, finding, reason, prompt, tool argument or result. An action that did not take effect, such as a refused resume or a second cancel, leaves no entry. **An action whose entry cannot be written does not happen**, and a transcript is not returned unless its read is recorded.

**Provenance.** The trail of one change, composed from the journal and from the records of each context (the runs with their agent versions, models and tool calls, the reports, the risk with its policy version, the gates and who decided, and the pull request with who merged it). It holds no content. Ask by work item, or by the full SHA of a commit:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/provenance
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/commits/<full sha>/provenance
```

The answer is 404 for an unknown work item or commit. `missing` names each link that should be there and is not: `JOURNAL` (the work item started before the journal, so what people did to it and the hashes from before are unknown), `MODEL_CALLS`, `CONTENT_HASH`, `ARTIFACT` and `MERGED_BY` (the platform named nobody). Links that are not due yet are not missing, a change that needed no approval says `NOT_NEEDED`, and content that was deleted after its retention is marked `contentDeleted` and still has its hash.

**The lookup by commit** finds the merge commit of a pull request, also after a squash, and each commit that the factory pushed for it. After a rebase merge GitHub makes new commits and names only the last, so look for the others by the `ASF-Work-Item` line of their message; commits that people pushed to the branch are not found. `git blame` leads from a line to its commit, and this from the commit on.

**The journal itself**, oldest first, at most 500 entries a call (100 without `limit`); `after` is the `last` of the answer before:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/audit-entries?workItemId=<id>&limit=50"
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/audit-entries?after=<last>"
```

**To check a transcript** against its hash, take the bytes that were recorded while they exist, and hash them (the API renders the JSON anew, so its text can differ):

```bash
podman exec asf-db psql -U asf -d asf -At -c "select convert_from(content, 'UTF8') from agent_execution.model_call_content where call_id = '<call id>'" | head -c -1 | sha256sum
```

**What it protects against.** Stray statements and mistakes: triggers refuse `update`, `delete` and `truncate` on `governance.audit_entry`, and no code deletes entries. It does not protect against somebody who controls the control plane or administers the database: the owner of the table can drop the triggers, and the control plane uses one database user. A separate owner of the table, or a chain of hashes that is anchored elsewhere, would be a change of its own. A model call that the gateway had not yet reported when it was killed has no entry, and `seq` shows the order of writing, not of the events: a gap proves nothing. Entries hold names of people, and nothing removes them, so set a retention in your own backups if your rules ask for one.

**Upgrade.** Replace the control plane only. The first start adds `governance.audit_entry` and two indexes of `change_delivery`; events that wait in the outbox are read with the new fields empty, and no workflow has to finish first, as `dbos.application.version` stays the same. Earlier work has no entries, and its provenance says so. To go back, replace the control plane with its release: it ignores the table, the new fields and the new events, so what happens meanwhile has no entries. Note the time of the rollback, because the journal does not show that gap for work that began before.

### Audit packs

A release whose workflow says `release.audit-pack: true` gets a pack when it is submitted, before anybody signs, so that approvers sign what is in it: the digest that each signature names covers the SHA-256 of the manifest.

| File | Holds |
| --- | --- |
| `manifest.json` | Format `asf-audit-pack/1`, the release, its commits, the workflow and policy versions, the links that provenance names as missing, and the SHA-256 of each file above the sign-off |
| `traceability.csv` | A row for each acceptance criterion, work item without one and change from outside: requirement, version, criterion, work item, pull request, merge commit, tests or statement |
| `work-items/<id>.json` | The [provenance](#audit-trail) of the work item as it was at the submission |
| `reports/<id>.json` | The verifications of its stages, and the reports of Tester, Reviewer and Security |
| `scope.json`, `statements.json`, `notes.txt`, `outside-changes.json` | The decisions about the scope of the iterations, the statements of people, the notes, and the changes from outside the factory |
| `sign-off.json` | The digest, the hash of the manifest and who signed what; added by the last signature |

A pack holds no conversation, argument of a tool call or prompt, only their hashes. The findings and reports are **words of agents** and are not checked. A missing link does not hold the release, as what was not recorded cannot be recorded later; a change that has no requirement, urgent reason or statement does.

Operators, auditors and those with an approver role of the release in the project download it; everybody with access to the project gets the matrix alone:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" -o pack.zip localhost:8080/projects/<key>/releases/<number>/audit-pack
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/projects/<key>/releases/<number>/traceability
```

The ZIP is not compressed and every entry has the same time, so two downloads are the same byte for byte. To check the files against the manifest, and the manifest against the sign-off:

```bash
unzip pack.zip -d pack && cd pack
jq -r '.files[] | "\(.sha256)  \(.name)"' manifest.json | sha256sum -c
test "$(sha256sum manifest.json | cut -d' ' -f1)" = "$(jq -r .manifestSha256 sign-off.json)" && echo "manifest as signed"
```

**Kept for good.** The files are rows of `change_delivery.audit_pack_file`, whose triggers refuse `update`, `delete` and `truncate`; nothing removes them, so back up this table with the database. A submission that was refused or taken back keeps its files, marked with `not-signed.json`. As for the journal, this protects against mistakes and not against whoever administers the database. A pack of 100 work items with 10 runs each, with reports of 4 KB, is about 14 MB.

## What the sandbox protects against

Agents run code that nobody has reviewed, and a file in a repository can tell them what to do. The factory assumes that they obey, so these limits are set on the sandbox and not left to the model. Each has a test that runs on every build, with Docker or Podman; CI runs them with [isolated sandboxes](#isolate-sandboxes) too.

| An agent in its sandbox cannot | Tested by |
| --- | --- |
| Reach the network, including anything that listens on the host; with an `egress` list, only the listed hosts through the proxy, never a private address | `SandboxIT`, `SandboxEgressIT`, `ContainmentIT` |
| Read the credentials, keys, API tokens or environment of the factory, or learn where the repository was cloned from | `SandboxIT`, `ContainmentIT` |
| Act as root, hold or gain capabilities, or change the system files | `SandboxIT` |
| Use more memory or processes than its limits, or more disk space than its workspace, and so stop other work | `SandboxIT`, `ContainmentIT` |
| Use the host's kernel, unless sandboxes are set to share it | `SandboxIT`, `ContainmentIT` |
| Run code outside the sandbox through Git hooks or settings, or change files outside it through links | `ContainmentIT` |
| Hold up its run with a command that does not end, or keep its sandbox past its lifetime | `SandboxIT` |

The tests are [`SandboxIT`](asf-execution/asf-execution-adapter-docker/src/test/java/dev/asf/execution/adapter/docker/SandboxIT.java) and [`ContainmentIT`](asf-e2e-tests/src/test/java/dev/asf/e2e/ContainmentIT.java). They set smaller limits than the [defaults](#configuration).

With sandboxes [on a cluster](#sandboxes-on-a-cluster), "the host" above is the node that runs the sandbox, and the same tests run there (`scripts/verify.sh cluster`).

It does not protect against:

- **A fault in gVisor or the container tool, or a side channel of the processor.** An isolated sandbox is not a virtual machine. A sandbox with `ASF_SANDBOX_ISOLATION=shared-kernel` uses the host's kernel, and a fault there lets generated code out.
- **What the patch does after you apply it.** The patch is untrusted work: it can change scripts and build files, and add links that point outside your repository. Review it before you apply or run it.
- **What the agents can read going to Claude.** They can read the whole repository, its history and the sandbox image. Keep secrets out of all three.
- **The account that runs the factory.** Every call needs a [key or token](#keys-and-users), but processes that run under the same account of one machine can read each other's keys, and whoever holds a key can act as that process. All agent workers share one identity: any of them can report on any run.
- **Heavy use of the processor.** Each sandbox has a limit, but no test checks it, and many sandboxes together can use all of the machine.

## Keys and users

Every call to the factory is authenticated. The processes sign their calls with keys of their own, and people and systems call the public API with an API token. In the [web portal](#web-portal) people sign in with a password. No process starts without the keys that it needs, and there is no setting that turns this off.

Create the keys once, from the repository root:

```bash
scripts/identities.sh init
```

It writes into `.asf/`, which Git ignores, readable only by you: a key pair for the control plane, the LLM gateway, the tool gateway and the agent worker, and an empty list of users. A second run creates only what is missing. Then add yourself. The token is printed once and only its hash is stored, so keep it, here in the variable that the commands below use:

```bash
export ASF_TOKEN=$(scripts/identities.sh add-user me operator)
```

To use the [web portal](#web-portal), give yourself a password too. The script asks for it twice, without showing it, and stores only a hash that is slow to guess from:

```bash
scripts/identities.sh set-password me
```

Run it again to replace the password. Restart the control plane after each, which ends the sessions of that user. A user without a password can only call the API.

| Role | May |
| --- | --- |
| `requester` | submit intents to the [projects](#projects) that they are a member of and to the default project, read the work of those, and answer, retry, pause, resume and cancel it |
| `operator` | all of that in every project, set up and change projects, change [budgets](#budgets), list and replay [failed events](#events-that-could-not-be-delivered), and read [transcripts](#transcripts) |
| `auditor` | read the work of every project and [transcripts](#transcripts), and change nothing. It cannot have an approver role: the users file with one stops the start |
| `monitor` | report [alerts](#incidents), and nothing else. It is for a monitoring system: no approver role, no password |

### Approvers

Deciding a [gate](#gates-and-approvals) takes an approver role, which any user can have besides `requester` or `operator`. Neither of those two includes it. The roles are the names that the gates of your workflows and your [policy](#risk-tiers) use, `code-owner` and `security` in the shipped ones. Whoever has `security` can also [activate a policy version](#change-the-policy) and approve [runbooks](#runbooks), and `on-call` decides about [actions on production](#actions-on-production). In a [project](#projects), a role counts only for the members to whom the project assigns it. Give them after the role of the user:

```bash
export ASF_APPROVER_TOKEN=$(scripts/identities.sh add-user alice requester code-owner)
```

Add `--slack <member ID>` to tell a user [in Slack](#notifications-in-slack).

It is `approves: [code-owner]` in the entry of the user. Somebody with every right is an `operator` with all approver roles. `requester` is no approver role that a user can have: it stands for whoever submitted the work, and with it in the file the control plane does not start. Nobody can approve the code of what they submitted, so **working alone needs a second user**: submit and approve the [specification](#specifications) with one token, and approve the code with the other. A change of tier 3 needs two different approvers besides the requester. The factory cannot know that two users are one person, so whoever adds users must see to that.

At startup the control plane warns about each approver role of the current workflow and the active policy that no user has, about what a [project](#projects) lacks, and if nobody has `security`. Work that reaches such a gate waits until you have added one, or cancel it.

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

### Proxies between agent workers and the LLM gateway

The answer to a model call can take many minutes. The gateway therefore turns the response of a call that is not over after `ASF_LLM_HEARTBEAT_INTERVAL` (10 seconds) into an event stream and sends a comment line in each interval until the answer or the failure follows as one event. A proxy or load balancer between the two processes must:

- allow an idle connection for more than 15 seconds, the longest interval; with the default interval, anything above 10 seconds works
- pass data on as it comes, without buffering the response; nginx does so because the gateway sends `X-Accel-Buffering: no`, other proxies may need to be told

A worker gives up a call and tries it again when its stream is silent for 45 seconds (`asf.worker.model-idle-timeout`), and no call takes longer than 60 minutes (`asf.worker.model-timeout`).

**Stopped calls.** When the connection of a worker closes, because the worker died, the run was cancelled or its claim was lost, the gateway notices within two intervals and stops the call to Claude. Only what Claude reported until then is recorded and counted towards the budgets, which leaves out most of the output: Claude reports the number of output tokens only at the end, and nothing before an answer starts. A worker whose machine or network vanishes closes no connection; its call usually runs to its end.

**Upgrade.** Replace the LLM gateway and the agent workers in either order; the gateway first is the usual one. Each works with an older other one as before, and calls only stay alive once both are new. Nothing in the database or `dbos.application.version` changes, and going back needs nothing.

## Pull requests

When the last stage and its [gate](#gates-and-approvals) have passed, the control plane can push the change to GitHub and open one pull request, instead of leaving you the patch. It is on for a repository when its entry in `config/repositories.yaml` has `github`:

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        url: https://github.com/acme/my-service.git
        github: acme/my-service
        base: main
```

`github` is the owner and the name; `base` is the branch that the pull request targets, and the default branch of the repository if you leave it out. The branch of the factory starts at the commit that the sandbox cloned, which is the commit in `X-Base-Commit` of the patch. A repository without `github` ends as before, `DONE` with a patch.

`url` must hold the base branch of GitHub: a round after feedback starts in a sandbox that checks out a commit of the base branch from it. Point it at the repository on GitHub, or at a mirror that is kept current; with a mirror that lags, the round fails at the checkout and the work item is blocked.

`checks` is optional. It names the checks and commit statuses whose failure sends the work back; the others are ignored. Without it, every one counts:

```yaml
        checks: [build, test]
```

`builds.rerun` is optional and `false`. With it, the factory tells [flaky builds from broken ones](#flaky-and-broken-builds):

```yaml
        builds:
          rerun: true
```

**Create the GitHub App.** Only the control plane gets credentials, and they are short-lived:

1. Create a GitHub App for your account or organisation, with exactly these repository permissions: *Contents: read and write*, *Pull requests: read and write*, *Checks: read-only*, *Commit statuses: read-only* and *Actions: read-only*, and *Deployments: read-only* if a repository has [releases with a production environment](#deployments). For a repository with [runbooks](#runbooks), *Actions* is *read and write*. Nothing else, and no webhook. The last three let the factory read the checks of a pull request and the logs of failed ones. An App that lacks them still delivers and follows reviews, conflicts, merges and closings, but not checks, and the control plane logs once for each repository which permission is missing. **An App that exists already** needs the three permissions added, and an owner of each installation must accept them, before checks are followed.
2. Install it only on the repositories that you list with `github`.
3. Download its private key (PEM) and put it where only the control plane can read it, such as `chmod 600`. Set `ASF_GITHUB_APP_ID` and `ASF_GITHUB_APP_KEY_FILE` for the control plane, and `ASF_PUBLIC_URL` for the link in the description. The control plane does not start with `github` and no valid App, and says which setting is missing. Nor does it start with `github` where it cannot run Git, with which it pushes.
4. Protect the default branch of each repository, so that nothing can be merged without a review and no check can be skipped. That also keeps the App from merging, which is what you want unless a project allows [merging without a person](#merging-without-a-person); that section says what to change then.

For each delivery the control plane signs a token of the App, trades it for an installation token that is limited to that one repository, and pushes with it. The token lasts an hour at most, reaches Git only in its environment, and is never in a command line, a file, a log or the sandbox. Agents never see it.

**What people see.** The branch is `asf/<work item id>`. It has one commit, by `asf[bot]`, whose message is the first line of the intent and the work item as a trailer, on top of that commit; its tree is the change that the control plane collected from the sandbox, the same that `/work-items/<id>/changes` gives. The pull request has the intent, the approved [specification](#specifications) with the tests that cover each criterion, the risk tier and its reasons, who approved the change and with which role, and the reports of the agents. What the agents wrote is put in code spans, so that a mention, an issue number or a closing keyword in it does nothing. The description is cut at the limit of GitHub.

While the control plane pushes and opens it, the work item is `DELIVERING`. Then it is `IN_REVIEW`, which waits for people on GitHub (see [Review](#review-on-github)), and:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/pull-request
```

<!-- example: GET /work-items/{id}/pull-request -->
```json
{
  "status": "OPEN",
  "number": 42,
  "url": "https://github.com/acme/my-service/pull/42",
  "branch": "asf/7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "commit": "9f2c4a0d6a1f3e7b8c5d2e1f0a9b8c7d6e5f4a3b",
  "reason": null,
  "mergeCommit": null,
  "checkedAt": "2026-01-02T03:04:05Z",
  "feedback": [],
  "builds": [],
  "automaticMerge": { "state": "OFF", "reasons": [], "grounds": null }
}
```

The answer is 404 for work that was never delivered, such as work on a repository without `github`. `status` is `REQUESTED` while it is being made, `OPEN`, `REVISING` while agents work on feedback, `MERGED` once people or the [factory](#merging-without-a-person) did that, `CLOSED` once people did, `FAILED` with a `reason`, `EMPTY` when the change had nothing to deliver (the work item is `DONE` without a pull request), or `WITHDRAWN` after a cancel. `commit` is the latest head of the branch that the factory saw, `mergeCommit` is set once the pull request is merged, `checkedAt` is when the factory last looked at it on GitHub, and `feedback` is what it returned to the agents, oldest first: the `kinds` (`REVIEW`, `CHECKS`, `CONFLICT`), the time, whether it counted as a rework round, and the first 500 characters of the text. `builds` are the [failed builds](#flaky-and-broken-builds) of its commits.

**When it fails.** A failure that repeating can fix, such as GitHub being down or slow, is retried by itself with growing delays; the work item stays `DELIVERING`. One that repeating cannot fix, such as a key that GitHub refuses, a repository that the App is not installed on or a change that is not the one that was approved, makes the work item `BLOCKED` with the reason. Fix the cause and [retry](#blocked-paused-and-unwanted-work); it delivers again and finds the branch and the pull request that exist. It is safe to repeat at any point: there is one branch and one open pull request for a work item.

**Cancel** a work item that is `DELIVERING` or `IN_REVIEW` to stop the delivery, and to close its pull request. The branch is removed too, unless people pushed commits to it: then it stays. A work item that is `DONE` cannot be cancelled.

### Flaky and broken builds

For a repository with `builds.rerun`, a failed check of a pull request of the factory is not returned at once. When the whole build of the commit has ended, the control plane asks GitHub to run the failed jobs again, once for a commit. If every failed check then passes, the build was **flaky**: nothing goes back to the agents and no rework round is counted. If one fails again, the build is **broken** and goes back as any failed check does, and the Coder is told that the failure repeated. A review or a conflict does not wait for the repetition.

A failure is broken without being repeated if one of the failed checks cannot be run again: a commit status, a check of another application, or one that waits for a person. So is a build that a person has run again already, and one that the App may not run again; the log says so once for each repository. A repetition that GitHub has not started after 10 minutes counts as not done.

**The main branch.** With `builds.watch` the factory looks at the builds of the base branch, at the interval of followed pull requests:

```yaml
        builds:
          watch: true
          rerun: true
```

It follows one commit until its checks have ended, and only then takes the head, so that a busy branch is still judged. A cancelled check is neither passed nor failed; a commit that still runs after six hours is left for the newer head. When a commit is broken, one [diagnosis](#diagnose-a-failed-build) starts by itself, and no other until a commit of the branch passes again. It is posted as a comment on the failed commit, its requester is `factory`, and it has the project and budgets of its repository. No user may be named `factory` while a branch is watched: the control plane does not start. It does not start either without a workflow for diagnoses. **Each time the branch breaks, one agent run is paid for without anybody asking.** Two repositories that watch the same branch of one GitHub repository are refused.

**The permission.** Running jobs again needs *Actions: read and write* on the GitHub App, accepted in each installation. The App then can also start workflows and delete runs; the factory asks for that right only for the call that runs jobs again, in a token that can do nothing else. **Jobs that deploy or publish run again too** if they failed or depend on a failed one: leave `builds.rerun` off for a repository where that is not safe.

`GET /build-failures?repository=<name>` lists the failed builds that the factory judged in the last 90 days, newest first, at most 100, to everybody with access to the [project](#projects) of the repository. A build that a person runs again and that then passes is listed as flaky if the factory still looks at it.

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" 'localhost:8080/build-failures?repository=my-service'
```

```json
[
  {
    "commit": "9f2c4a0d6a1f3e7b8c5d2e1f0a9b8c7d6e5f4a3b",
    "state": "FLAKY",
    "repeated": true,
    "checks": [{"name": "test", "url": "https://github.com/acme/my-service/actions/runs/1/job/2"}],
    "foundAt": "2026-01-02T03:04:05Z",
    "judgedAt": "2026-01-02T03:14:05Z"
  }
]
```

`state` is `REPEATING`, `FLAKY` or `BROKEN`; `repeated` says whether the jobs ran a second time.

### Review on GitHub

After the pull request opens, the control plane looks at it every `ASF_GITHUB_POLL_INTERVAL` (default `PT2M`, at least `PT30S` unless `ASF_GITHUB_API_URL` is on this machine). It calls GitHub and nothing calls it: there is no webhook, no public endpoint and no secret to share. Feedback, merges and closings that happened while the control plane was down are noticed at its first look after the start. A look that fails because GitHub is slow, answers with a server error or limits the rate is skipped and done again later; it changes no work item. Requests carry the last ETag, which GitHub does not count against its limit when nothing changed. One installation may make 5,000 requests an hour; at the default interval that is about 30 pull requests that change all the time, and many more that are quiet.

`ASF_FEEDBACK_MAX_CHARS` (default 32000) limits what one round of feedback sends to the agents; each log keeps its last 200 lines and 8 KB.

The work item is `IN_REVIEW` and waits. Each of these sends it back to the stage that its workflow names as [`feedback-to`](#change-the-workflow), the Coder in the shipped one, or else to the first stage, and every stage and gate after it runs again, so that people approve the new change:

| Feedback | What the Coder gets | Rework round |
| --- | --- | --- |
| Failed checks of the latest commit, once all checks of that commit have finished, [repetitions](#flaky-and-broken-builds) included | The names of the failed checks, their summaries and the end of their logs, as output of a machine | Counts as one. When the [rounds](#change-the-workflow) are used up, the work item is `BLOCKED` with the failed checks at that stage; retry or answer runs it again |
| A review that requests changes, from someone with *write*, *maintain* or *admin* on the repository | The review and its comments with file and line, as the words of a person, naming the reviewer. Each review returns once | Counts as none, and allows the full number of rounds again, as a request for changes at a gate |
| A conflict between the branch and the base branch | The files in conflict. The sandbox holds the change applied to the head of the base branch with conflict markers, and the commit that follows merges the base branch into the branch | Counts as none |

A review, a comment or check output may tell the agents what to do, but it is data: it is marked as such, cut to a limit, and the tools and gates apply to what the agents then do as always. Approvals, plain comments, reviews of those who may not write, checks that still run, checks of an older commit and checks that `checks` does not name do nothing. A base branch that moved without a conflict does nothing either: use GitHub's *Update branch*.

**People's commits are kept.** A round starts from what the branch holds, with the commits of people, and the factory only adds to the branch: one commit on top of its head, a merge commit after a conflict, and it never forces a push. If a person pushes while a round runs and the two changes merge, the factory pushes a merge of both. If they conflict, or the change still holds conflict markers, nothing is pushed, the work item is `BLOCKED` with the files, and the branch keeps what the person wrote: resolve it on the branch and [retry](#blocked-paused-and-unwanted-work). A round whose sandbox cannot start, because the same file was added on both sides or because `url` lacks the base branch, blocks the work item with the reason: it must be solved on GitHub, and a retry then starts from the same earlier state, so cancel it and submit the work again if it keeps failing.

**Who may approve.** Those who authored or committed a commit that people pushed to the branch cannot decide about the change at its gate, and `GET /work-items/<id>/gates` lists them as `authors`. For that, an approver names their GitHub login in the [users file](#keys-and-users), with `scripts/identities.sh add-user <name> <role> <approver role> --github <login>`; an approver without one cannot decide a change that holds commits of people, and can decide one that only agents wrote.

**Merged and closed.** When the pull request is merged, by people or [by the factory](#merging-without-a-person), whatever the work item is doing, it is `DONE`, shows the merge commit, its runs stop and its open gates are withdrawn. When they close it without merging, the work item is `CANCELLED` with the reason `pull request closed`; the branch stays, and the factory does not follow a pull request that people reopen. A work item can be paused in review: feedback that arrives meanwhile waits for the resume, and resuming without feedback goes back to review.

**Upgrade and going back.** To a release that follows pull requests, first add the permissions *Checks*, *Commit statuses* and *Actions* (read-only) to the GitHub App and accept them in each installation; until then pull requests are followed without checks. Let the old control plane [finish its open workflows](#open-workflows), as `dbos.application.version` changes, and then replace it. The first start adds the new tables. Add `github` to the users file for the approvers who also commit. Then replace the execution runtime and the tool gateway: with older ones the factory works, but a round cannot start from a conflict. Work items that were `DONE` with an open pull request stay `DONE`; their merges and closings are only recorded in `GET /work-items/<id>/pull-request`. To go back, no work item may be `DELIVERING` or `IN_REVIEW`, nor in a round that came from review: the old release does not know these. Wait for the pull requests to be merged or closed, or cancel the work, and check that this counts 0. Then finish the open workflows again and replace the control plane; the execution runtime and the tool gateway may stay. The old release ignores the new tables, and the branches and pull requests that exist stay on GitHub. It cannot read what only the new release writes, though: it answers 500 for a work item that got feedback from its pull request, and for the pull request of a change that people merged or closed. This history comes back with the next upgrade.

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from work_management.work_item where status in ('DELIVERING', 'IN_REVIEW') or in_review"
podman exec asf-db psql -U asf -d asf -c "select count(*) from change_delivery.change_set where status in ('REVISING')"
```

### Merging without a person

A [project](#projects) can let the factory merge its pull requests by itself, up to tier 0 or up to tier 1 of the [policy](#risk-tiers). It is off everywhere until an operator with the approver role `security` turns it on, and the default project cannot have it. Under the policy that ships, only documentation and tests have tier 0 and **nothing has tier 1**.

Add `automaticMerge` to the project, with the share of merges that people review afterwards (`reviewShare`, 1 to 100, default 100):

```json
"automaticMerge": { "highestTier": 0, "reviewShare": 100 }
```

A request without the field keeps the setting, and `{"enabled": false}` removes it. Allowing it, raising the tier and lowering the share need the role `security`; any operator can turn it off, lower the tier or raise the share. The project needs a member who approves as `code-owner`, and a workflow version with the checks `secrets`, `code`, `dependencies` and `tests`; for tier 1 also a last stage whose agent only judges the change. All shipped versions from `simple@1.2.0` on fit.

**What a repository needs.** Only a repository whose settings name the checks that count takes part, as a check that GitHub has not created yet cannot be told from one that does not exist:

```yaml
asf.sandbox.repositories.my-service.checks: [build, test]
asf.sandbox.repositories.my-service.github.merge-method: merge   # or squash or rebase; merge is the default
```

A merge commit keeps the commits that [provenance](#audit-trail) finds. **Let the App bypass the review rule of the branch protection, and that rule only.** Keep the required checks in a rule without exceptions, so that GitHub itself refuses a merge with a failing check. Without the bypass, each pull request waits for people with the refusal of GitHub as its reason, and nothing else happens. Do not turn this on for a repository whose CI gives secrets to pull requests.

**What merges.** After each look at an open pull request without feedback, the factory merges it, at the exact commit that it delivered, if all of these hold:

- each named check exists for the head and succeeded; one that is missing, skipped, cancelled or passed only when the factory repeated it does not count;
- no person took part: no commit, no review other than an approval (in any round), not a draft, and the work item is not paused;
- the project allows the tier, judged now by the active policy and never lower than assessed before, and each approver role that is required then or now has approved this change;
- every verification passed, with no open finding of medium severity or higher;
- the workflow version fits, automatic merging is not stopped, and fewer than `ASF_AUTOMATIC_MERGE_MAX_WAITING_REVIEWS` (10) reviews of the project wait.

The checks ran on a merge with the base branch as it was then; [`builds.watch`](#flaky-and-broken-builds) finds a base branch that breaks afterwards, and a repository that wants more requires branches to be up to date. The factory does not update a branch that is behind, revert a merge or use GitHub's auto-merge. `automaticMerge` of `GET /work-items/<id>/pull-request` says whether it is `OFF`, `WAITING` for something that passes by itself, `HELD` for a person or `MERGED`, with every reason, and for a merge its grounds. The description of a new pull request says that the factory may merge it, and how to prevent that.

**To give paths tier 1**, publish a [policy version](#change-the-policy) with a rule such as this, with an example in `tests.yaml`, and activate it:

```yaml
rules:
  - name: internal-tools
    tier: 1
    paths: ["tools/**"]
```

**Stop it.** An operator or a security approver stops all automatic merging, in the portal from every page or with:

```bash
curl -i -X POST localhost:8080/automatic-merging/stop -H "Authorization: Bearer $ASF_TOKEN"
```

No further merge starts from then on; one that GitHub is carrying out ends within a minute. People merge as ever. Only an operator who also has the role `security` lifts the stop, with a reason: `POST /automatic-merging/resume` with `{"reason": "..."}`. The stop holds across restarts and for every control plane. `GET /automatic-merging` says whether it runs.

**Reviews afterwards.** The factory draws the share of each project at random when it records a merge. A code owner of the project who did not request the work decides once, in the portal or with:

```bash
curl -H "Authorization: Bearer $ASF_APPROVER_TOKEN" localhost:8080/merge-samples
curl -H "Authorization: Bearer $ASF_APPROVER_TOKEN" -H 'Content-Type: application/json' localhost:8080/work-items/<id>/merge-sample -d '{"mergeCommit": "<sha>", "defect": false}'
```

A defect needs a `description`, and counts against the version of the agent of the stage to which defects return: a [canary](#try-a-version-on-part-of-the-work) with too many of them falls back. The decision is final and reverts nothing; submit an intent to fix it. A merge counts as [accepted without changes](#see-how-delivery-goes) only once its review found no defect.

**Going back.** Stop automatic merging first, wait a minute, and then deploy the earlier release, which never merges. Its figures count automatic merges as accepted.

## Work from issues

A person sets a label on a GitHub issue, and the factory starts one work item from its title and description. **That person is the requester**, not who wrote the issue: they vouch for its text, so an issue of an outsider can become work. Nothing about the work differs from work submitted over the API: the same stages, checks, gates and budgets. Specifications and changes are approved in the portal, the API or Slack, never by a comment.

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        url: https://github.com/acme/my-service
        github: acme/my-service
        issues:
          label: factory
          max-open: 5   # the default
```

**Set it up.**

1. Give the [GitHub App](#pull-requests) the permission *Issues: read and write* and accept it in each installation. Without it the control plane logs the repository and the permission once, and everything else works as before. The token for issues has that right for one repository and nothing else.
2. Set `ASF_PUBLIC_URL` and `ASF_PORTAL_DIR`: every comment leads to the portal.
3. Give each user who may start work their `github` login in the users file. With `issues` in any repository, **two users cannot have the same login**, compared without case. If somebody has a second user to approve with, put `github` on the user that submits; a commit of theirs then no longer keeps the second one from approving.
4. Add `issues` to a repository with `github`, and restart. Labels that are on issues already start nothing until they are set again.

The control plane does not start, and names the setting, if `issues` lacks `github` or a label, has a `max-open` below 1, if `ASF_PUBLIC_URL` or `ASF_PORTAL_DIR` is missing, or if two repositories have the same `github` and label.

**What a GitHub account can do.** In these repositories, a GitHub account of a user is as good as their API token for starting work and for answering questions, and never for a gate. Setting a label needs rights in the repository. An answer counts only from the account that set the label, by its numeric ID, and only if the comment was not edited.

**What starts.** The title and description as they were when the label was set. If either changed afterwards and before the work started, nothing starts and the issue asks to set the label again. HTML comments and invisible characters are left out, and the description is marked for the agents as words of people that change none of their rules. Comments of the issue are not part of the work.

**What is posted, and who reads it.** Everybody who can read the issue reads:

- one comment about the progress, kept current, with links to the work item, the pull request and similar open work (by ID, without titles);
- the question when work is blocked, in the words of the agent. **Your next comment is the answer**, so a remark below a question is taken as one;
- that the specification waits for approval, that the pull request is open, and that the work ended without a merge.

No costs and no findings are posted. A question can quote what an agent saw, such as an answer of an [external tool](#external-tools): do not set `issues` on a public repository whose agents have external tools. Comments are brought up to date every `ASF_ISSUE_REPORT_INTERVAL` (15 s), and issues are looked at every `ASF_GITHUB_POLL_INTERVAL`, so allow up to that long after a label or an answer.

**The limit.** A label can be set on a whole page of issues with one click, and each starts work that costs money. At most `max-open` work items of the issues of a repository are open at a time; blocked work does not count. The others wait, in the order in which they were labelled.

**Start again, and stop.** An issue has one piece of open work: setting the label again while it goes on starts nothing. When it has ended, remove the label and set it again for a new attempt from the present text. Removing the label or closing the issue stops work that still waits, and **does not cancel work that has started**: cancel it in the portal. The pull request begins with `Closes owner/name#12`, so merging it into the default branch closes the issue.

**Upgrade and going back.** The first start adds the schema `issue_tracking` and nullable columns. Add the permission to the App first, then `issues` to repositories. To go back, remove `issues` first; the previous release runs on the new schema, and work that has started goes on without reports in its issue.

## Releases

A release collects what was merged since the last one, asks the approver roles of the project to sign it off, tags the signed commits and records where they are deployed. A [project](#projects) has releases if its workflow has a `release` block; the default project has none. Two shipped versions have one, for projects that choose them:

| | `standard@1.2.0` | `regulated@1.0.0` |
| --- | --- | --- |
| Stages | as `standard@1.1.0`: specify, implement, test, review, security | specify, plan, implement (with [tasks](#tasks-that-run-in-parallel)), test, review, security |
| Specification | approved by the requester | approved by the requester, [signed](#signed-approvals) |
| Change | a code owner from tier 1, security from tier 2 | a code owner at every tier, security from tier 2, signed |
| [Iterations](#iterations) | as projects choose; a product owner approves the scope | required; a product owner signs the scope, and a change of it also needs a QA lead |
| Release | a release manager | a release manager and a QA lead, signed, with an [audit pack](#audit-packs) |

A project of `regulated` names members with the roles `code-owner`, `security`, `product-owner`, `release-manager` and `qa-lead`, and each needs a password. With `ASF_WORKFLOW=standard`, new work of the default project follows `standard@1.2.0`, which for it is `1.1.0`. It gives evidence; whether that is enough for a regulation is for the people who use it.

```yaml
release:
  approvers: [release-manager, qa-lead]   # each role another person
  signature: true                         # with the password, see Signed approvals
  audit-pack: true                        # see Audit packs
```

Only a definition that results in a change and has a stage for the specification can have releases, as the criteria come from there. A project is complete only if each role has a member who holds it and, with `signature`, a password.

**Preparing.** A requester or operator with access prepares it under *Releases* of the project in the [portal](#web-portal), or over the API, with a version and, for each repository, the commit that it ends at (without one, the head of the base branch):

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' localhost:8080/projects/<key>/releases -d '{"version": "1.4.0", "from": {"my-service": "v1.3.0"}}'
```

The first release of a repository needs `from`, a commit or tag to start after; later ones start at the last signed release. A version has letters, digits, `.`, `-` and `+`. A project has one release that is not signed or cancelled at a time. The factory reads the commits from GitHub and counts each along the first parents as work of the factory or as a **change from outside**, such as a pull request of a person or a direct push. More than 2,000 commits are refused, never cut.

**What holds the sign-off** is listed first on the page and in `openPoints`:

| Point | Closed by |
| --- | --- |
| A criterion without a test that the Tester named as passing | A *statement* that says how it was verified |
| A change from outside, or, with an audit pack, a work item without requirement or urgent reason | A statement, likewise |
| A build of the released commit that runs or is broken | A passing build, or another commit. A flaky one counts as passed; a commit without any check holds nothing |
| A merge that the factory has not recorded yet | Reading the release again |

A statement has an author, a time and up to 4,000 characters, and can speak for several points. **Whoever made one cannot sign that release.** The Tester's word that a test covers a criterion is shown as that; the factory does not prove it.

**Notes.** The list of changes is computed by the factory and is always shown. You can write notes, which at first are that list, and ask an agent for a draft; a draft never replaces what a person wrote unless somebody takes it.

**Signing off.** `submit` fixes the content under a digest, and each approver role approves or refuses that digest, each by another person, in the portal or over `POST .../approve` and `.../refuse`. A refusal needs a comment and returns the release to a draft, as does taking it back; earlier decisions no longer count and stay on record. Who can decide sees the release under *Approvals*, `GET /release-approvals` and, where configured, in [Slack](#notifications-in-slack).

### Tags

After the last signature the factory creates an annotated tag on exactly the signed commit of each repository: `releases.tag-prefix` of the repository (`v` if it has none) and the version. It starts no deployment.

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        github: acme/my-service
        releases:
          tag-prefix: v            # the default
          production: production   # the environment that counts
```

A tag is never moved or removed. Submitting is refused where one of that name is on another commit; prepare the release under another version. What GitHub refuses, such as a rule that protects tags, is shown on the release, and an operator tries again with `POST .../tags` or the button. A release with a tag can no longer be cancelled. The App's *Contents: read and write* covers tags, and a tag of the App starts workflows that listen for tags.

**To deploy what was signed, and only that,** let the pipeline start on the tag and on nothing else, and protect the tags so that only the App creates them:

```yaml
on:
  push:
    tags: ['v*']
```

The factory cannot prevent a deployment that does not wait for its tag. It records it and marks it.

### Deployments

For a repository with `releases.production` the control plane reads the deployments that GitHub records, at `ASF_GITHUB_POLL_INTERVAL`. Give the GitHub App the permission *Deployments: read-only* and accept it in the installation; without it nothing is read, the control plane says so once in its log, and everything else works. Every successful deployment to production is recorded, with or without a release, and so is one of a release's commit to another environment once a release of the repository is tagged; an earlier commit deployed again shows a rollback, and failed ones are not recorded. A signed release claims the deployments of its commit that were recorded before it.

A pipeline that GitHub does not know reports its deployments itself, with the token of a requester or operator. The same report twice is recorded once, so give the time of the deployment:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' localhost:8080/projects/<key>/releases/<number>/deployments -d '{"repository": "my-service", "environment": "production", "deployedAt": "2026-01-02T03:04:05Z"}'
```

A repository without releases, such as one of the default project, reports the same way, with the full ID of the commit. Only its production environment is accepted, and `environment` may be left out:

```
curl -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' localhost:8080/deployments -d '{"repository": "my-service", "commit": "<40 characters>", "deployedAt": "2026-01-02T03:04:05Z"}'
```

For each deployment to production, the work items merged since the deployment before it are deployed, also without a release, which then have no version. The first deployment that the factory knows has nothing to compare with and counts no work.

A repository is in production with its first successful deployment there, and the release once all of those that name one are. A deployment to production from before the last signature says so. Work items show their release and deployments, a requirement is `DEPLOYED` once all its work is in production, and the dashboard shows the [time from intent to production](#see-how-delivery-goes). The journal and the provenance of a change name the release and its deployments, without any text of a person or agent.

### Checking deployments

The factory can tell whether a deployment made things worse. Name the signals of a repository in `config/repositories.yaml`, next to its production environment:

```yaml
releases: { production: production }
telemetry:
  window: 30m        # measured on each side of the deployment; from 1m to 6h
  settle: 5m         # left out after it; up to 6h
  signals:
    - name: error-rate
      query: 'sum(rate(http_requests_total{job="shop",code=~"5.."}[5m])) / sum(rate(http_requests_total{job="shop"}[5m]))'
      worse: higher  # or lower
      by: 50%        # the relative change that counts
      floor: 0.01    # values below this never count
```

Set `ASF_TELEMETRY_URL` of the control plane to a server with the HTTP API of Prometheus, and `ASF_TELEMETRY_TOKEN_FILE` to a file with a bearer token if it asks for one. The deployment in containers passes `ASF_TELEMETRY_URL` on and mounts no token file yet. A query must give one series. Without the server, or with a setting that is wrong, the control plane does not start.

After `settle` and `window`, the factory compares the median of each signal over the window before the deployment with the one after it. No model is involved. The answer is `PASSED`, `REGRESSED`, `SUPERSEDED` if another deployment of the repository fell within the window, or `UNKNOWN`: less than half of the samples on either side, a query that the server refuses, or a server that cannot be read for an hour. `UNKNOWN` never counts as passed. Deployments that are more than a day old when the factory learns of them are recorded and not checked.

`GET /deployment-checks`, with `?repository=` for one, shows the last checks with both values of each signal, of the repositories whose project you see. A regression is journaled, and with [Slack](#notifications) the people with the approver role `on-call` in the project are told, or the operators if there is nobody.

**Upgrade and going back.** Replace the control plane, with its portal; the other processes need no change. The first start adds tables and columns. To go back from a release that records deployments without a release, first remove them: `delete from change_delivery.deployment where project is null; delete from work_management.work_item_production where version is null;`. Then, to go back further, finish or cancel open releases, decide open gates that need a signature, let projects choose a workflow version without `signature` or `release`, and remove `config/workflows/standard-1.2.0.yaml` and `regulated-1.0.0.yaml`, which the release before cannot read. It ignores the new tables; tags stay on GitHub. What it cannot show is everything about releases: their records, signatures, audit packs and deployments are there again after the next upgrade.

## Incidents

An *incident* is something wrong in production. An alert of your monitoring opens one, and so does a [check of a deployment](#checking-deployments) that finds a regression. The factory has an agent analyse it and, if a [runbook](#runbooks) allows, proposes an action that a person decides about. Nothing acts on production by itself. The web portal lists incidents under *Incidents*, and `GET /incidents`, with `?repository=` for one, and `GET /incidents/<id>` return them, of the repositories whose project you see.

### Alerts

Add a user for your monitoring system. It can report alerts and do nothing else. Restart the control plane afterwards:

```bash
export ASF_MONITOR_TOKEN=$(scripts/identities.sh add-user alertmanager monitor)
```

`POST /alerts` takes the body of an [Alertmanager webhook](https://prometheus.io/docs/alerting/latest/configuration/#webhook_config), at most 100 alerts. Each alert names its repository, as in `config/repositories.yaml`, in the label `repository`. In Alertmanager:

```
receivers:
  - name: factory
    webhook_configs:
      - url: https://factory.example.com/alerts
        http_config:
          authorization:
            credentials_file: /etc/alertmanager/factory-token
```

Or by hand:

```bash
curl -H "Authorization: Bearer $ASF_MONITOR_TOKEN" -H 'Content-Type: application/json' localhost:8080/alerts -d '{"alerts": [{"status": "firing", "fingerprint": "f1", "labels": {"repository": "my-service", "alertname": "ErrorRateHigh"}, "annotations": {"summary": "Errors are up"}, "startsAt": "2026-01-02T03:04:05Z"}]}'
```

The answer says for each alert which incident it belongs to, or why it was refused; it is 400 if all were. A repository has one open incident for each fingerprint, so a repeated alert joins it. An alert with the status `resolved` marks it there and closes nothing.

The analysis is a work item of its own, requested by `factory`, by the agent `sre`. It starts from the commit that is deployed, so the factory must know a [deployment](#deployments) to production of the repository. The agent gets the alerts, the signals and what recent deployments brought, all marked as data, and can change nothing. At most `ASF_INCIDENTS_MAX_OPEN` incidents of one repository are analysed at a time, and an incident without an analysis says why. The report holds the probable causes, whether the evidence points to one, affected services and suspect changes. It is what an agent claims: it starts nothing.

### Runbooks

A runbook names what may be done to production. Each action starts a workflow of the repository; the factory deploys nothing itself. Put one file for each version in `config/runbooks/<name>/<version>.yaml`:

```yaml
runbook: my-service
version: 1.0.0
repository: my-service
actions:
  - id: rollback
    kind: rollback   # or other
    title: Deploy the previous version
    workflow: deploy.yml
    ref: main
    inputs: { commit: "${previousCommit}" }
```

The repository needs `github`, its App the permission *Actions: read and write*, and the workflow a `workflow_dispatch` trigger with the inputs named. An input is a fixed text, `${previousCommit}` or `${deployedCommit}`, which the factory fills in; nothing that an alert or an agent says reaches an input. Two runbooks of one repository cannot have an action with the same ID.

The control plane publishes the files at startup. A published version never changes, and a wrong file stops the start. A version counts only once a person with the approver role `security` has approved it as it is; until a newer one is approved, the approved one still counts. `GET /runbooks` shows each version with its digest, and the approval names it:

```bash
curl -H "Authorization: Bearer $ASF_APPROVER_TOKEN" -H 'Content-Type: application/json' localhost:8080/runbooks/my-service/1.0.0/approvals -d '{"digest": "<of GET /runbooks>", "reason": "Read and tried"}'
```

### Actions on production

A report may name one action of an approved runbook. After a regression of a deployment, the rollback is proposed also if the analysis fails or names none. The proposal waits at a [gate](#gates-and-approvals) for a person with the approver role `on-call` in the project, in the portal or in [Slack](#notifications-in-slack), which shows the report, the action and every input. Requested changes have the incident analysed again with the comment.

An approved action is started once. If the answer of GitHub is lost, for example because the control plane stopped, the outcome is *unknown*: the people on call are told, and it is **never started again by itself**. Look at the workflow runs of the repository. With [telemetry](#checking-deployments), the factory then compares the signals with those before the deployment of the incident and says whether they recovered.

A person with the role `on-call` ends an incident with `POST /incidents/<id>/close`, which also ends its analysis and withdraws a waiting approval, and may start a hotfix with `POST /incidents/<id>/hotfix`: ordinary work in their name, with the report as data, and every stage, check and gate of any other work. Both are buttons in the portal. A new alert after closing opens another incident.

**Upgrade and going back.** The first start adds tables. Without `telemetry`, runbooks and a `monitor` user nothing changes. To go back, first remove the `monitor` users and cancel open analyses; the release before ignores the new tables.

## Review a pull request of a person

The factory also reviews pull requests that people wrote, on a repository that is configured for [pull requests](#pull-requests). Nothing starts a review by itself: no label, no webhook, and not the opening of a pull request. A requester or operator asks:

```bash
curl -i localhost:8080/pull-request-reviews -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"repository": "my-service", "pullRequest": 7}'
```

The answer is 202 with the work item, whose `pullRequest` names what it reviews. A request is checked at once, and a refused one creates nothing:

| Status | When |
| --- | --- |
| 400 | The repository is not configured with `github`, or GitHub has no such pull request (or the App cannot read it) |
| 409 | The pull request comes from a fork or from a repository that is gone, is closed or merged, was opened by the factory, or has a review that has not ended (the answer names its work item); or no workflow for reviews is configured |
| 503 | GitHub does not answer: try again |

**What happens.** The control plane fetches the pull request and takes its changes against the commit where its branch parted from the base branch, as of its latest commit then. Two agents look at them in a sandbox, `pull-request-reviewer` for correctness and `pull-request-security` for security. Neither can change the pull request: what they do in their sandbox is thrown away, and no token that they or their sandbox see can write to GitHub. They get the title and description, marked as the words of the author, and no comments of people. A change over `ASF_MAX_CHANGE_SIZE` blocks the work item.

**What is posted.** One review that only comments: it never approves, requests changes, merges or pushes, and no person is asked before it is posted, whatever the tier. It has a comment beside the code for each new finding on a line that the diff shows, and a summary with the other findings, the [risk tier](#risk-tiers) with its reasons, suggested tests, what the agents checked and the reviewed commit. It says that agents wrote it. Mentions, issue numbers and closing keywords in it are in code spans, so that nobody is notified and nothing is closed. At most 50 comments are posted; what the limits of GitHub cut is counted in the summary and stays readable at the work item. If newer commits arrived meanwhile the review says so; if the pull request was merged or closed, nothing is posted and the work item is `CANCELLED` with that reason.

**What it does not check.** The factory's own [scans](#checks-of-a-change) for secrets, unsafe code, dependencies and weakened tests do not run on a pull request: such a problem is found only if an agent notices it. The review says so. Forks are not reviewed, and nothing answers replies to a review.

**What it costs.** Two agent runs, about what the last two stages of an intent cost, within the [budgets](#budgets) of the work item. On 23 December 2026, with `claude-opus-5-5`, two real reviews of a change to one small script cost **$0.18** and, after a fix, **$0.21**, in 8 model calls each. A larger change costs more.

**Asking again.** Request the review again after new commits. The agents then get the findings that the previous posted review left open, as claims to check, and report only new ones on their lines; open ones are listed in the summary, fixed ones only counted. A finding that an agent does not mention stays open.

**Looking it up.** The work item goes `RECEIVED`, `IN_PROGRESS`, `DELIVERING` (while the review is posted) and `DONE`:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/review
```

It gives the `status` (`REQUESTED`, `IMPORTED`, `POSTED`, `FAILED` with a `reason`, `WITHDRAWN`), the pull request, the reviewed `commit`, the address of the posted review and the `findings` with their `state` (`NEW`, `OPEN` or `FIXED`). For the work item of an intent the answer is 404.

**When it fails.** A failure that may pass is retried by itself. One that repeating cannot fix blocks the work item: a [retry](#blocked-paused-and-unwanted-work) imports the pull request again if it was not imported, and otherwise posts the same review without running an agent. An `answer` is refused before the first stage, as no agent would read it. Posting is safe to repeat: there is one review on the pull request for a work item. Cancel a work item to stop a review; one that GitHub has accepted already stays, as GitHub does not delete submitted reviews.

**Upgrade and going back.** Let the old control plane [finish its open workflows](#open-workflows), as `dbos.application.version` changes, and deploy `config/workflows/review-1.0.0.yaml`, `config/agents/pull-request-reviewer` and `pull-request-security` and `config/artifact-types/report/3.0.0.json` with the control plane; replace all five processes together. The first start adds a table and two columns and publishes the workflow, the agents and the report type. The GitHub App needs no new permission. An installation with its own `config/workflows` and no `review` workflow starts as before and refuses requests. One with its own `ASF_AGENTS_DIR` that uses the shipped workflows must add the two roles first: a workflow that names an unknown role stops the start. To go back, first let every review end or cancel it, so that this counts 0; then remove `review-1.0.0.yaml` and the two roles and replace the processes with the old release, which does not know the setting `result` of a workflow.

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from change_delivery.pull_request_review where state not in ('POSTED', 'WITHDRAWN')"
```

## Diagnose a failed build

The factory explains why the build of a pull request that a person wrote failed. Nothing starts this by itself: a requester or operator asks, for a repository that is configured for [pull requests](#pull-requests):

```bash
curl -i localhost:8080/build-diagnoses -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"repository": "my-service", "pullRequest": 7}'
```

The answer is 202 with a work item of the kind `DIAGNOSIS`, for the latest commit of the pull request at that moment. It is 400 for a repository that is not configured for pull requests or a number that GitHub does not know; 409 for a pull request that is closed, comes from a fork, was opened by the factory, has a diagnosis in progress, has checks that still run or no failed check that counts, and where no workflow for diagnoses is configured; and 503 when GitHub does not answer.

**What happens.** The control plane reads the failed checks and the end of their logs, at most the last 1,000 lines and 24 KB of each of five jobs. For a repository with [`builds.rerun`](#flaky-and-broken-builds) it first runs the failed jobs again; if they pass, the build is flaky, the factory says so in the comment and no agent runs. Otherwise the agent `build-analyst` looks at the changes of the pull request in a sandbox. Logs, check summaries, the title and the description are given to it as data. What it changes in the sandbox is thrown away. It costs one run, within the budget of the work item. A diagnosis of a one-line break in a repository of a few files cost $0.07 with `claude-opus-5-5`; a long log or a large repository costs more.

**What is posted.** One comment review, which neither approves nor requests changes: the commit, whether the failure repeated, the kind of cause, the explanation, the evidence, a suggested fix, what was tried, and the failed checks. It says that an agent wrote it, and nothing in it notifies anybody. A suspicion that a failure is flaky is named as one and counts for nothing. If newer commits were pushed meanwhile the comment says so; if the pull request was merged or closed, nothing is posted and the work item is `CANCELLED`. To repair the build, apply the fix yourself or [submit it as an intent](#run): the factory changes nothing here.

A broken [main branch](#flaky-and-broken-builds) that the factory watches is diagnosed without a request. The agent then gets the commits since the branch last passed and looks at the failed commit; the comment goes on that commit, also when a later one has passed meanwhile, which it says. With [Slack](#notifications-in-slack), the author of the commit is told if the users file links their `github` login, otherwise the operators.

`GET /work-items/<id>/diagnosis` gives the commit, the failed checks, what the agent claims, the state and the address of the comment.

**Workflow.** Diagnoses follow `config/workflows/diagnosis-1.0.0.yaml`, or the workflow that `ASF_DIAGNOSIS_WORKFLOW` names: `result: diagnosis`, exactly one stage, whose agent produces a diagnosis and has `changes: discard`. Without a file the control plane starts and refuses requests.

**Upgrade and going back.** Let the old control plane [finish its open workflows](#open-workflows), as `dbos.application.version` changes, and deploy `config/workflows/diagnosis-1.0.0.yaml`, `config/agents/build-analyst` and `config/artifact-types/diagnosis` with the control plane; replace all five processes together. The first start adds the tables and columns and publishes the workflow, the agent and the type. An installation with its own `ASF_AGENTS_DIR` that uses the shipped workflows must add the role first. To go back, turn `builds` off, let every diagnosis end or cancel it, remove the workflow, the agent and the type, and deploy the old release. The old release does not know the result `diagnosis`. It starts, works, and lists and counts the finished diagnoses, but `GET /work-items/<id>` of one answers 500, so its page in the portal does not open, and `/work-items/<id>/diagnosis` does not exist there. Both come back with the next upgrade.

## Raise the test coverage of a path

A requester or operator asks for tests for a path of a configured repository, with optional `notes`. Nothing else starts this work: there is no schedule.

```bash
curl -i localhost:8080/test-generations -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"repository": "my-service", "path": "src/main/java/com/example/orders", "notes": "Mind the rounding"}'
```

The answer is 202 with the work item. `path` is relative to the repository, without `..` or control characters, at most 200 characters; `.` is the whole repository. A request is checked at once, and a refused one creates nothing:

| Status | When |
| --- | --- |
| 400 | `repository` or `path` is missing, the repository is not configured, or the path is not inside it |
| 409 | No workflow for tests is configured, or the repository does not say how its [coverage is measured](#add-a-repository) |
| 503 | The repositories cannot be read: try again |

Whether the path exists is not checked there: the agent that looks blocks the work item with the reason.

**What a repository needs.** `coverage` in `config/repositories.yaml`, and test code that the factory recognizes: the files that match `paths` of a rule in `tests` of [config/quality.yaml](#checks-of-a-change), and those of `test-code`, which names test data and helpers. Only Java ships. For another language add a rule to `tests` or a pattern to `test-code`, together with the coverage settings; otherwise no file is test code and the work blocks after its rounds. Without `test-code` the paths of the rules decide alone.

**What happens.** The shipped `tests@1.0.0` has two stages. The `test-writer` writes the tests. The `test-reviewer`, which cannot change them, judges whether they would fail if the code were wrong. Before that stage passes, the factory checks itself that only test code changed (`test-only`) and that the line coverage of the whole repository rose (`coverage-gain`), besides the usual [checks of a change](#checks-of-a-change). An unmet criterion or a defect of the tests returns the work to the writer, at most 3 times; then the work item is `BLOCKED`. A build that fails or does not end in 10 minutes without the change blocks the work item at once; one that fails only with the change is an unmet criterion. The gain is that of the whole repository, not of the requested path alone, and there is no target to reach.

Tests are tier 0 in the shipped [policy](#risk-tiers), so normally nobody is asked before the pull request. The pull request shows the coverage before and after in covered lines and percent, as the factory measured it. A commit that a person pushed to its branch does not count against `test-only`; a change of product code by an agent still does.

**Defects.** A test that shows a defect in the product code is not delivered, and the product code is not repaired. The writer reports the defect with the test that shows it. It is in the pull request, and it can be read from the work item, also when there is no pull request because no passing test was left (the work item is then `DONE`):

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/reports
```

It gives the latest report of each stage with its `stage`, `role`, `text` and `findings`, all written by an agent. Anyone who may read the work item may read them.

**What it costs.** Two agent runs, and two more for each round that returns the work to the writer, within the [budgets](#budgets) of the work item. On 23 December 2026, with `claude-opus-5-5`, a real request for tests of one small shell script cost **$0.37** in 15 model calls and took about two minutes; coverage went from 0 to 7 of 7 lines. An earlier attempt, whose coverage report had no `LF` and `LH` lines, was read as 0 of 0 lines, returned to the writer and ended `BLOCKED` after **$1.46**; such a report now blocks at the first measurement. Try the coverage command on the repository before you ask.

**Upgrade and going back.** Deploy `config/workflows/tests-1.0.0.yaml`, `config/agents/test-writer` and `test-reviewer` and `config/quality.yaml` with the control plane; the first start publishes the workflow and the agents. There is no database migration and `dbos.application.version` stays the same. An installation with its own `config/workflows` and no `tests` workflow starts as before and refuses requests; one with its own `ASF_AGENTS_DIR` that uses the shipped workflows must add the two roles first. To go back, first let such work end or cancel it, as the old release does not know the two checks; then remove `tests-1.0.0.yaml`, the two roles and the key `test-code`, and deploy the old release.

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

4. Execution. With Podman, also set `ASF_CONTAINER_CLI=podman`. It [isolates sandboxes](#isolate-sandboxes): with rootless Podman set `ASF_SANDBOX_RUNTIME=asf-runsc`, and without gVisor `ASF_SANDBOX_ISOLATION=shared-kernel`. It needs a UTF-8 locale and refuses to start without one, because Java would replace non-ASCII characters in commands with `?`. A desktop terminal usually has one; a service or a container often does not. To set it, where `LC_ALL` and `LC_CTYPE` would override `LANG`:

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

Submit an intent, then follow the `Location` header until the status is `DONE`, `AWAITING_APPROVAL` when [people must decide](#gates-and-approvals), at first you about the [specification](#specifications), or `BLOCKED` when it [needs you](#blocked-paused-and-unwanted-work). Each intent makes many billed calls to Claude: one for every step an agent takes, up to 100 per run and within its [budgets](#budgets).

```bash
curl -i localhost:8080/intents -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"repository": "my-service", "text": "Validate the IBAN checksum in the payment form"}'
```

Ask first whether somebody has already asked for the same. The answer lists at most three open work items of the repository, the most similar first, or none:

```bash
curl localhost:8080/intents/similar -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"repository": "my-service", "text": "Validate the IBAN checksum in the payment form"}'
```

It compares words, so it misses what is worded differently, and it leaves out reviews, diagnoses and requests for tests. It stores nothing, and `POST /intents` accepts an intent whatever it says. The portal asks by itself when you submit an intent, and shows what it finds before it submits anything.

The requester of the intent is the user of the token. The commands below need it too, in the shell where `ASF_TOKEN` is set.

Get the result as a patch, with the commit it applies to in the `X-Base-Commit` header:

```bash
curl -i -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/changes
```

### Find work

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/work-items?repository=my-service&status=BLOCKED&status=PAUSED"
```

lists the work items, newest first, filtered by `project`, `repository`, `stage` and `status` if you name them; `project` and `status` can be repeated. `started=false` finds work that has had no stage yet. A page has 25 of them, or as many as `limit` says (1 to 100). `next` is null on the last page; otherwise send it back as `before`, with the same filters, to get the following one. New work that arrives meanwhile moves nothing.

<!-- example: GET /work-items -->
```json
{
  "items": [
    {
      "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
      "repository": "my-service",
      "project": "default",
      "title": "Validate the IBAN checksum in the payment form",
      "status": "BLOCKED",
      "stage": "test",
      "blockedReason": "Which country codes are allowed?",
      "requester": "ann",
      "receivedAt": "2026-12-15T09:10:00Z",
      "tier": 2,
      "cost": { "usd": 1.2345, "complete": true }
    }
  ],
  "next": null
}
```

`title` is the first line of the description. `tier` is null until a change was assessed, and `cost` until an agent started; with `complete` false, a model call had no known price and is missing in `usd`.

`GET /work-items/<id>` shows one of them:

<!-- example: GET /work-items/{id} -->
```json
{
  "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "repository": "my-service",
  "project": "default",
  "description": "Validate the IBAN checksum in the payment form",
  "status": "AWAITING_APPROVAL",
  "stage": "test",
  "blockedReason": null,
  "workflow": "simple@1.1.0",
  "delivering": false,
  "inReview": false,
  "pullRequest": null,
  "requester": "ann",
  "receivedAt": "2026-12-15T09:10:00Z",
  "kind": "CHANGE",
  "requirement": null,
  "urgentReason": null,
  "campaign": null,
  "issue": null,
  "reworkRounds": 0,
  "clarifications": [
    { "stage": "implement", "kind": "ANSWER", "question": "Which country codes are allowed?", "answer": "All of SEPA" }
  ],
  "actions": ["CANCEL", "PAUSE"],
  "stages": [
    { "stage": "implement", "state": "DONE", "approvers": [], "runsTasks": false },
    { "stage": "test", "state": "CURRENT", "approvers": [{ "role": "code-owner", "fromTier": 2 }, { "role": "security", "fromTier": 3 }], "runsTasks": false }
  ]
}
```

- `kind` is `CHANGE`, `REVIEW` ([of a pull request](#review-a-pull-request-of-a-person)), `DIAGNOSIS` ([of a failed build](#diagnose-a-failed-build)) or `TESTS` ([a request for tests](#raise-the-test-coverage-of-a-path)).
- `actions` are those that the [state allows](#blocked-paused-and-unwanted-work) now, whoever asks. An auditor cannot carry them out.
- `stages` are those of the workflow version of this work item: `DONE`, `CURRENT` or `UPCOMING`, with the roles that approve after the stage and the tier from which each is needed. After a return to an earlier stage, the later ones are upcoming again. A cancelled work item keeps the stage that it had reached.
- `clarifications` hold what people and the pull request said, oldest first. Its `kind` is `ANSWER`, `REQUESTED_CHANGE`, `REVIEW`, `CHECKS` or `CONFLICT`.

Review it before you apply it with `git apply`: an agent wrote it. Unless the work item passed a gate and is `DONE`, no person has approved it. For a repository with [pull requests](#pull-requests), the work item is `IN_REVIEW` while the pull request is open, and `DONE` once people merged it. The agents' reports are in the database:

```bash
podman exec asf-db psql -U asf -d asf -c "select stage, status, result, output from agent_execution.run order by requested_at"
```

### See where work is

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/overview?project=payments"
```

counts the open work items of the projects that you may see, or of those among them that you name with `project`, which can be repeated. A project that you may not see adds nothing, like one that does not exist.

<!-- example: GET /overview -->
```json
{
  "open": 9,
  "awaitingDecision": 2,
  "stages": [
    { "place": "NOT_STARTED", "stage": null, "working": 1, "waiting": 0, "blocked": 0, "paused": 0 },
    { "place": "STAGE", "stage": "implement", "working": 3, "waiting": 0, "blocked": 1, "paused": 1 },
    { "place": "STAGE", "stage": "security", "working": 0, "waiting": 2, "blocked": 0, "paused": 0 },
    { "place": "REVIEW", "stage": null, "working": 0, "waiting": 1, "blocked": 0, "paused": 0 }
  ],
  "blocked": {
    "count": 1,
    "items": [
      {
        "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        "title": "Validate the IBAN checksum in the payment form",
        "project": "payments",
        "repository": "my-service",
        "stage": "implement",
        "reason": "Which country codes are allowed?",
        "actions": ["ANSWER", "CANCEL", "RETRY"],
        "since": "2026-12-15T10:30:00Z",
        "exact": true
      }
    ]
  },
  "iterations": [
    {
      "project": "payments",
      "number": 3,
      "goal": "Customers can pay by bank transfer",
      "endsAt": "2026-12-24T09:00:00Z",
      "committed": 5,
      "finished": 2
    }
  ],
  "campaigns": [],
  "reviews": [],
  "automaticMergingStopped": null
}
```

Each open work item is counted once: before its first stage (`NOT_STARTED`), in its `STAGE`, while the factory opens its pull request (`DELIVERY`), or while people look at that (`REVIEW`). Work that is blocked or paused in delivery or in review is counted at its last stage. Places without work are left out. In each place, `working` counts what agents or the factory work on, and `waiting` what waits for a person. `awaitingDecision` is how many wait at a gate, whoever may decide it; [`GET /gates`](#gates-and-approvals) lists those that you can decide.

`blocked` has the work that you can answer or retry: how many there are, and the 20 that have waited the longest since they were blocked the last time. It is empty for an auditor. With `exact` false that time is not known, as the work was blocked before the [audit journal](#audit-trail) existed, and `since` is when its intent arrived. `iterations` has the active ones, with how many of their committed requirements are delivered. `campaigns` has the [campaigns](#maintenance-campaigns) that run or are stopped, for operators and auditors, and is empty for others. `reviews` are the [automatic merges](#merging-without-a-person) that you can review, and `automaticMergingStopped` names who stopped automatic merging and since when, for operators and auditors.

### See how delivery goes

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/delivery-figures?days=14&project=payments"
```

compares the last `days` (7, 14, 30 or 90; 30 if you name none) with the same time before. `project` is as in the overview. The period ends at `until`, which is not part of it: now, or a time that you send.

<!-- example: GET /delivery-figures -->
```json
{
  "days": 14,
  "from": "2026-12-01T09:10:00Z",
  "until": "2026-12-15T09:10:00Z",
  "leadTime": {
    "count": 12,
    "medianSeconds": 93600,
    "change": { "previous": 108000, "verdict": "BETTER", "reason": null }
  },
  "acceptance": {
    "count": 10,
    "accepted": 7,
    "unknown": 1,
    "notReviewed": 0,
    "share": 0.7,
    "change": { "previous": 0.75, "verdict": "WORSE", "reason": null }
  },
  "cost": {
    "count": 9,
    "averageUsd": 4.2,
    "complete": false,
    "cameToNothing": { "count": 2, "cost": { "usd": 3.15, "complete": true } },
    "change": { "previous": 4.9, "verdict": null, "reason": "LOWER_BOUND" }
  },
  "timeToProduction": {
    "count": 8,
    "medianSeconds": 266400,
    "change": { "previous": null, "verdict": null, "reason": "NO_PREVIOUS_DATA" }
  }
}
```

- **Lead time** is the median time from the intent to the merge of the pull request, or to the end of the work in a repository without pull requests. It includes the time that work waited for people.
- **Time to production** is the median time from the intent to the first [deployment](#deployments) to production, for the work items that reached production in this time. A later deployment of the same work does not count, and without recorded deployments the value is null.
- **Acceptance** is the share of the pull requests that were merged, or that people closed, in this time that were accepted without changes: merged, and nobody asked for changes at a gate about the change, asked for them in a review that returned the work, or committed to the branch. Failed checks, conflicts and a specification that its requester returned do not count against it. Neither does a merge commit that only brings in the base branch, also if a person resolved a conflict in it and kept the lines of the factory as they were. A merge commit in which a person rewrote, dropped or added anything counts as a commit, also if the conflict left them no other way than to combine both edits in one line. `unknown` merged pull requests are left out, as it is not known whether people committed to them: they are from before the factory recorded that, GitHub did not answer after the merge, or a merge commit could not be compared. What the [factory merged](#merging-without-a-person) counts as accepted only once its review found no defect, as not accepted if it found one, and is otherwise left out and counted in `notReviewed`.
- **Cost** is the average cost of the work items whose pull request was merged, over all their runs. `cameToNothing` is the work that was cancelled, also by closing its pull request. With `complete` false, a model call had no known price, and the amount is a lower bound.

Each figure says how many work items it counts. Without any, its value is null, never zero. `verdict` is `BETTER`, `WORSE` or `EQUAL`, or null for a `reason`: `NO_DATA`, `NO_PREVIOUS_DATA` or `LOWER_BOUND`. Reviews of pull requests that people wrote are not counted. The figures reach back as far as the [audit journal](#audit-trail).

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" "localhost:8080/delivery-figures/work-items?figure=acceptance&days=14&until=2026-12-15T09:10:00Z"
```

lists the work items that a figure counts: `lead-time`, `time-to-production`, `acceptance` or `cost`. Send the `until` of the figures, and work that ends meanwhile changes nothing.

<!-- example: GET /delivery-figures/work-items -->
```json
{
  "figure": "acceptance",
  "days": 14,
  "from": "2026-12-01T09:10:00Z",
  "until": "2026-12-15T09:10:00Z",
  "items": [
    {
      "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
      "title": "Validate the IBAN checksum in the payment form",
      "project": "payments",
      "repository": "my-service",
      "pullRequest": "https://github.com/acme/my-service/pull/7",
      "receivedAt": "2026-12-13T09:10:00Z",
      "endedAt": "2026-12-14T11:10:00Z",
      "leadTimeSeconds": null,
      "accepted": false,
      "reasons": ["GATE", "COMMITS"],
      "cost": null
    }
  ]
}
```

`leadTimeSeconds`, `accepted` with its `reasons`, and `cost` have a value only for their own figure. The reasons are `CLOSED`, `GATE`, `REVIEW` and `COMMITS`.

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
  "agents": [
    {"role": "coder", "version": "1.2.0"},
    {"role": "tester", "version": "1.2.0"}
  ],
  "runs": [
    {
      "runId": "5f0c6a7e-2b1d-4c53-9a0e-3d2f8b6c1a90",
      "stage": "implement",
      "agentRole": "coder",
      "agentVersion": "1.2.0",
      "status": "SUCCEEDED",
      "attempts": 1,
      "calls": 1,
      "inputTokens": 1200,
      "cacheWriteTokens": 18000,
      "cacheReadTokens": 42000,
      "outputTokens": 3100,
      "costUsd": 0.1652,
      "costComplete": true,
      "models": ["claude-opus-5-5"],
      "task": null
    },
    {
      "runId": "c7a4d1e2-8f63-4b0a-b5d9-1e6a2c4f7b38",
      "stage": "test",
      "agentRole": "tester",
      "agentVersion": "1.2.0",
      "status": "RUNNING",
      "attempts": 1,
      "calls": 1,
      "inputTokens": 900,
      "cacheWriteTokens": 9000,
      "cacheReadTokens": 12000,
      "outputTokens": 800,
      "costUsd": 0.067,
      "costComplete": true,
      "models": ["claude-opus-5-5"],
      "task": null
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

The project owner keeps the prices up to date, through review like the repositories: check them against the [pricing page](https://platform.claude.com/docs/en/about-claude/pricing) whenever an [agent version](#agents) names another model or Claude's prices change, and update the date in the file. The LLM gateway reads the file at startup, and so does the control plane, which [publishes no agent version](#agents) whose model is not in it. Give both the same file, and keep a model listed while running work uses a version that names it.

### Budgets

Every work item has a budget in US dollars, and every run of it another. The LLM gateway checks both before each model call. Unless a person or the [project](#projects) sets others, they are $40 for a work item and $6 for a run. The budgets of a project apply to work items that have not made a model call yet; the others keep theirs. Show them, with what the work item cost so far and what is left of its budget:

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

**A budget can be exceeded by one call**, and that of a work item by one call for each of its [tasks](#tasks-that-run-in-parallel) that run at the same time. A call is allowed as long as anything is left, and is not cut off. With the default model and output limit, that is at most $1.28 for the output, plus the input.

**When a budget is used up**, the call is refused without reaching Claude, the run fails and the work item is `BLOCKED`. `blockedReason` says which budget it is, how large it is and what was spent, for example `Stage 'implement' failed: The budget of this run is used up: $6.12 of $6.00 spent`. `BudgetExceeded` is recorded in the outbox, and with [Slack](#notifications-in-slack) set up the operators get a message. As for any failed run, the unfinished work of the stage is lost. Raise the budget and then [retry](#blocked-paused-and-unwanted-work). A retry has the full budget of a run again. A retry without raising the budget of a work item that used it up is blocked again, without a model call.

**While the control plane is unreachable**, agents keep working only within what was left when the gateway last checked their run, less what their calls cost since. After that, and for a run that the gateway never checked, a call is answered with 503 and the worker tries again, so the recorded cost decides once the control plane is back. If the outage outlasts the retries of the worker, the attempt is lost. The gateway keeps count for each run on its own, so runs of [tasks](#tasks-that-run-in-parallel) that work at the same time can together exceed the budget of the work item then, and none of them its own by more than one call.

### Rework rounds

When the Tester, the Reviewer or the Security agent finds a defect, or a stage does not meet its [exit criteria](#checks-of-a-change), the work goes back to the Coder, who gets the findings and, from the Tester, the tests that show them. The stages from there on then run again on the new change. One return is a rework round, and all stages of a work item share them: the workflow that ships allows 3, so with it an intent whose defects are never solved takes up to 17 runs, each billed, before a person is asked, unless its [budget](#budgets) ends it sooner. After the last round the work item is `BLOCKED` with the open findings. Answer it to say that a finding is wrong or how to solve it, or retry it: either runs the blocked stage again and allows the full number of rounds again, as does a request for changes at a [gate](#gates-and-approvals), which itself counts as no round.

### Blocked, paused and unwanted work

A work item is also `BLOCKED` when a run failed, for example because an agent asked a question or could not finish; `blockedReason` says why. Retry the blocked stage, or answer and run it again:

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/retry
```

```bash
curl -i localhost:8080/work-items/<id>/answer -H "Authorization: Bearer $ASF_TOKEN" -H 'Content-Type: application/json' -d '{"answer": "Use the payment service"}'
```

Either way the stage starts in a fresh sandbox that holds the changes of the earlier stages and nothing from the failed run. The reason and your answer become part of the instructions of this run and of every later one. Both run the blocked stage again; the Coder follows a blocked Tester only if the Tester then finds defects. Each run is billed, and counts towards the [budget](#budgets) of the work item.

Pause a work item that is `RECEIVED`, `IN_PROGRESS`, `AWAITING_APPROVAL` or `IN_REVIEW`, and resume it later. A run that was already requested still finishes, and its result is kept; the next stage waits until you resume. If that run fails, the item is `BLOCKED`; if it was the last one and no [gate](#gates-and-approvals) asks for approval, the item is `DONE`.

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/pause
```

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/resume
```

Cancel a work item that is not `DONE`; one that is `DELIVERING` can be cancelled too, but not paused or answered, and one that is `IN_REVIEW` can be paused and cancelled but not answered or retried. It cannot be undone:

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/work-items/<id>/cancel
```

The item is `CANCELLED` at once, and its pull request, if there is one, is closed and its branch removed. Its run follows within a second: the agent's tools stop working, its result is ignored and its sandbox is removed. The worker notices only when it next renews its lease, up to 20 seconds later with the default `ASF_RUN_LEASE`, and may make a few more billed model calls until then. If the execution process is down, the sandbox stays until its lifetime ends.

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

A control plane delivers only events of the types that its release knows. It leaves others alone, without using up an attempt, for a control plane of the release that recorded them, and warns once an hour how many of each type wait: `outbox events of the type … wait: this release does not know it`. You see that after going back to an older release; the events are delivered after the next upgrade. The types that a release has removed or renamed are listed in `AuditEvents.RETIRED`, and pending events of these count as delivered.

This does not make it safe to run two releases side by side. If a new release does something new with an event that the old one knows too, the old one can deliver it first, and the new part never happens. `deploy/upgrade.sh` stops every control plane before it starts a new one.

### Transitions that failed

A delivered event starts a workflow that moves the work item on. If the control plane that runs it is lost, another one takes the workflow over after two minutes, or the same one as soon as it starts again. A workflow that was taken over five times and is still open is given up, with an `ERROR` in the log.

If a workflow ends in an error or is given up, nothing repeats it by itself: the event counts as delivered, and the work item stays where it is. An operator can list these transitions, each with its work item and error (`Given up: …` for the second kind), the oldest first and at most 500:

```bash
curl -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/transitions/failed
```

Once you have removed the cause, run one again, with the `id` from the list:

```bash
curl -i -X POST -H "Authorization: Bearer $ASF_TOKEN" localhost:8080/transitions/<id>/retry
```

The answer is 202, 404 for an unknown one and 409 for one that has not failed or was retried already. A retry that fails again is listed with an ID of its own. Transitions that failed before an upgrade are listed too, so this also moves work that is already stuck.

## Web portal

People who do not work with the API use the portal, which the control plane serves under `/portal`: a dashboard, a list of the work items, the page of each one, the approvals that wait for you, a form for intents, the [specification](#specifications) that they become, and the [projects](#projects). Their [requirements](#requirements-and-backlog) and [iterations](#iterations) are planned here too. Operators and auditors see the [agents](#agents): their versions and prompts, evaluations, canaries and releases. Operators publish, evaluate, try and release versions here. Operators and auditors also find the [agent runs](#run-traces) with their traces, open their steps and download them; operators replay a run and stop a replay. Operators set projects up in five steps, and can leave and go on later, also in another browser. It shows and does what the API lets you do, and the rules stay in the control plane.

Build it once, with Node 22.22 or later, and name the result when you start the control plane:

```bash
(cd portal && npm ci --ignore-scripts && npm run build)
```

```bash
export ASF_PORTAL_DIR=portal/dist
```

Then open [localhost:8080/portal/](http://localhost:8080/portal/) and sign in with your user name and [password](#keys-and-users). The [images of the deployment](#deploy-with-containers) bring the portal, and building them needs no Node. Without `ASF_PORTAL_DIR` the API works as before and nobody can sign in; the log says at the start whether the portal is served.

**Signing in.** The page sends the password once and keeps it nowhere. After five wrong ones in a row, a name has to wait for 30 seconds. The browser gets a session in a cookie that scripts cannot read and that no other site can use. It lasts 12 hours (`ASF_PORTAL_SESSION`) from the sign-in, also across a restart of the control plane, and ends when you sign out, when you are removed from the users file or when your password or token there is replaced (read at the next restart). The database holds only hashes of sessions.

**Before you offer it to others**, put a proxy that ends TLS in front of the control plane, as [described above](#between-machines), and set `ASF_PUBLIC_URL` to its `https` address. Without TLS, tokens and sessions can be read on the network. Without the address, the cookie is not restricted to `https`; the log at the start says which it is. With both, [pull requests](#pull-requests) link to the page of their work item.

**What you see.** Pages update by themselves every 5 seconds while their tab is visible, and say since when they are out of date if the factory does not answer. What an agent wrote is marked as its words and shown as plain text, and characters that cannot be seen, or that change how text is read, are shown as marks such as `[U+202E]`. A decision at a gate is offered only next to the change that it is about.

**The dashboard** is the first page. It shows [how delivery goes](#see-how-delivery-goes) in a period and for the projects that you choose, both kept in the address so that you can share it, with the work items behind each figure; [where the open work is](#see-where-work-is), each number leading to its list; what you can act on, the longest waiting first; and the active iterations. The figures are calculated when you open it and when you ask for it, and not every 5 seconds.

**What still needs the API:**

| To | Use |
| --- | --- |
| [Accept a false positive](#checks-of-a-change) | `POST /work-items/<id>/accepted-findings` |
| [Change a budget](#budgets) | `PUT /work-items/<id>/budget` |
| [Replay an event](#events-that-could-not-be-delivered) | `POST /events/<id>/replay` |
| [Retry a transition](#transitions-that-failed) | `POST /transitions/<id>/retry` |
| [Ask for a review](#review-a-pull-request-of-a-person) or for [tests](#raise-the-test-coverage-of-a-path) | `POST /pull-request-reviews`, `POST /test-generations` |
| Read a [transcript](#transcripts) as a whole and the [audit trail](#audit-trail) | their `GET` requests |

**To work on the portal**, run it with a control plane on port 8080 (`ASF_CONTROL_PLANE_URL` names another one), which must serve a built portal so that it lets you sign in:

```bash
(cd portal && npm run dev)
```

`scripts/verify.sh portal` checks, tests and builds it, and then uses it in a browser against the whole factory. [portal/AGENTS.md](portal/AGENTS.md) has its conventions.

## Deploy with containers

`deploy/` runs the factory on one host with Compose: PostgreSQL and the five processes, each in a container of its own. Sandboxes run on that host, or [on a cluster](#sandboxes-on-a-cluster). It needs rootless Podman 5 or later with `podman-compose`, systemd, [gVisor](#isolate-sandboxes) with `jq`, and Java 25 to build the jars. Podman 4.9, as in Ubuntu 24.04, does not restart a container whose process crashed, despite its restart policy. Docker is not supported: see [the container socket](#the-container-socket).

1. Create the [keys and a user](#keys-and-users), and list the repositories in `config/repositories.yaml` ([add a repository](#add-a-repository)).
2. Build the jars and the images, `asf/<process>:dev`. The base image is pinned by digest; Git is only in the images of the control plane and the execution process, `tar` and the docker command line (which the socket of Podman answers) only in that of the execution process:

   ```bash
   ./mvnw package -DskipTests
   ```

   ```bash
   deploy/build.sh
   ```

3. Give sandboxes a kernel of their own. Install gVisor and `asf-runsc`, and start a second Podman service whose containers all get that runtime, as Podman ignores the runtime that a client of its Docker API asks for. Your other containers, and the processes of the factory, keep the usual one:

   ```bash
   sudo scripts/install-runsc.sh
   ```

   ```bash
   mkdir -p ~/.config/containers/containers.conf.d ~/.config/asf ~/.config/systemd/user && cp deploy/containers/asf-runsc.conf ~/.config/containers/containers.conf.d/ && cp deploy/containers/sandboxes.conf ~/.config/asf/ && cp deploy/systemd/asf-sandboxes.socket deploy/systemd/asf-sandboxes.service ~/.config/systemd/user/
   ```

   ```bash
   systemctl --user daemon-reload && systemctl --user enable --now asf-sandboxes.socket
   ```

   On a server, let your user's services run without a login, or the socket stops when you log out, and execution can start no sandbox:

   ```bash
   loginctl enable-linger
   ```

4. Give each process its own secrets, in `deploy/run/`. This writes `deploy/.env`, which names your user ID, the container socket and the directory of local repositories, and a random database password. Add `ASF_GITHUB_APP_KEY=/path/to/key.pem` if you use [pull requests](#pull-requests), and run it again after you change keys, users or that key; for [Slack](#notifications-in-slack) add `ASF_SLACK_BOT_TOKEN` and `ASF_SLACK_APP_TOKEN` the same way. It starts a container through the [socket for sandboxes](#the-container-socket) and stops, before it writes anything, unless that has a kernel of its own and its memory limit:

   ```bash
   deploy/prepare.sh
   ```

5. Put the credentials for Claude into `deploy/run/env/llm-gateway.env`, such as `ANTHROPIC_API_KEY=...`. Only the LLM gateway has them.
6. Start everything. `deploy/compose.sh` runs `podman-compose` with the files of the deployment:

   ```bash
   deploy/compose.sh up -d
   ```

The API is on `http://127.0.0.1:8080`; use it as in [Run](#run). `ASF_API_PORT` in `deploy/.env` changes the port. All processes restart after a crash, and the control plane recovers its open workflows.

**Previews** are served on a second port, `http://*.preview.localhost:8085` on this machine (`ASF_PREVIEW_PORT` in `deploy/.env` changes it). To offer them to others:

- Give them a **domain of their own**, such as `*.preview.example.net` beside a portal on `factory.example.com`, never a name below the portal's domain, with a **wildcard DNS name and certificate**. Put a proxy that ends TLS in front of port 8085, which keeps the `Host` header, and set `ASF_PREVIEW_URL=https://*.preview.example.net` in `deploy/.env` (`ASF_PREVIEW_BIND` if the proxy is on another machine).
- Count their **memory**: each preview is a sandbox with `ASF_SANDBOX_MEMORY` and a door of 96 MB, and two of each while a new version replaces the old one. `ASF_PREVIEW_MAX` limits them.
- Tell people what an **application can do** there: it loads nothing from elsewhere, so fonts or scripts from a CDN are missing; WebSockets and service workers are refused; and it has no companion services, so a database must be embedded or in the image.

A repository that `config/repositories.yaml` gives as a local path must be visible to the execution process. Set `ASF_LOCAL_REPOSITORIES` in `deploy/.env` to the directory that holds it; it is mounted read-only at the same path. `config/` is mounted from the checkout and read at the start of each process, so restart the control plane after you change agents, workflows or policies.

### Scaling

Agent workers and control planes scale. The number of agent workers and `ASF_WORKER_CONCURRENCY` set how many runs go on at once, and the memory of the host limits it: each sandbox may use `ASF_SANDBOX_MEMORY` (4 GB). Change the number without stopping the other processes:

```bash
deploy/compose.sh up -d --no-deps --scale agent-worker=3 agent-worker
```

Name the service as shown: without it, `podman-compose` sets every other service to one container.

Use one LLM gateway, one tool gateway and one execution process. A second LLM gateway would not see the usage that waits in the first, and a run could exceed its budget.

**Several control planes** keep the factory going when one of them crashes or hangs. One is the default, without a proxy. To change their number, first stop the agent workers, which finish their runs, and remove the containers. The factory is down for a minute or so and loses no work; the database stays:

```bash
deploy/compose.sh stop agent-worker
```

```bash
deploy/compose.sh down --remove-orphans
```

Then set `ASF_CONTROL_PLANES=2` in `deploy/.env` (at most 10; remove the line for one), and start everything. Scale the agent workers again afterwards if you had more than one:

```bash
deploy/compose.sh up -d
```

HAProxy (`control-plane-proxy`) then publishes the ports, at the same address as before, and passes each request to a control plane that is ready.

- **What it covers.** The loss of a process, not that of the host or the database. New requests are answered by the others at once. A request that the lost one had received fails: agents go on, and a person tries again. A work item whose transition was interrupted goes on after about two minutes. A control plane that hangs without ending is left out after about six seconds.
- **Several machines.** Compose does not do this. You need a load balancer that asks each control plane for its [readiness](#health), the same `config/`, users file, keys and settings for all of them, synchronised clocks, as some leases follow the clock of the process, and enough connections in PostgreSQL: each control plane uses up to 10.
- **What counts per control plane.** `ASF_VERIFICATION_PARALLELISM` and `ASF_MERGE_PARALLELISM`: with two, twice as many sandboxes for checks and merges can run at once. The limit on wrong passwords: each control plane allows its own tries. The metric of work items by status: each reports all of them, so do not add them up.
- **What does not grow.** One control plane at a time looks at the pull requests on GitHub. When it is lost, another one starts within twice `ASF_GITHUB_POLL_INTERVAL`.

### Stopping an agent worker

A worker that is stopped takes no new run and finishes those it has, for at most `ASF_WORKER_SHUTDOWN_LIMIT` (`1h`); a run that is still going on then is left to another attempt. The grace period of the container must be longer: `ASF_WORKER_STOP_GRACE_PERIOD` (`70m`) and `ASF_WORKER_SHUTDOWN_TIMEOUT` (`65m`) in `deploy/.env` go with it. Set all three together, such as `10m`, `15m` and `20m`.

### Secrets

Each process mounts only its own private key, the public keys of its callers and what else it alone needs, read-only, from `deploy/run/secrets/<process>`: the control plane has the users file, the database password and the GitHub App key; the LLM gateway the credentials for Claude; execution the container socket; the tool gateway the credentials of [external tool servers](#external-tools); the agent workers only their key. The processes run as the user who owns these files, which stay readable by that user only. Do not give all the processes one environment file.

### Networks

The processes reach each other only as far as they must. The database is on a network with the control plane only; the agent workers, both gateways and the control plane share another; the control plane, execution and the tool gateway share a third. None of these has a way out to the internet. The control plane (GitHub and Slack), the LLM gateway (Claude) and execution (cloning) each have a network of their own that does, and the tool gateway one only if you use [external tools](#external-tools). Only the API of the control plane and the pages of previews are published, on `127.0.0.1`. Health ports are not. With [several control planes](#scaling) their proxy publishes these ports instead; it shares the second network with them, has a network of its own for the ports, and reaches neither the database nor execution. It has no secret, but as the API is not encrypted there, tokens and passwords pass through it; its log holds neither headers nor addresses of pages.

Processes that share a network reach each other in both directions; their [authenticated calls](#keys-and-users) decide there. The processes talk HTTP without TLS and warn about it at start; the networks never leave the host. A collector for traces and metrics (`ASF_OTLP_ENDPOINT`) must join the networks `agents` and `sandboxes`, as workers and the tool gateway have no way out.

### The container socket

The execution process creates the sandboxes through the socket of rootless Podman, which it gets as `/var/run/docker.sock`, and the sandboxes are siblings of its container, so they survive its restart. **Whoever holds the socket can start any container as the owner of the socket.** With rootless Podman that is your user, with no more rights than you have. With Docker in its default mode it would be root on the host: an agent that broke out of its sandbox, or a flaw in the execution process, would own the machine. That is why only rootless Podman is supported. The execution container runs without the label of SELinux, because that label keeps it from the socket.

That socket is `$XDG_RUNTIME_DIR/asf/sandboxes.sock` of `asf-sandboxes.socket`, which `ASF_CONTAINER_SOCKET` in `deploy/.env` names. Its service uses the same images and containers as your Podman, and differs only in the runtime.

### Access from other machines

Nothing but the API is published, and only on `127.0.0.1`. To offer it to others, put a proxy that ends TLS in front of it, as [described above](#between-machines), and set `ASF_PUBLIC_URL`. Do not publish the API itself with `ASF_API_BIND=0.0.0.0`: tokens would cross the network unencrypted.

## Upgrade

With the [containers](#deploy-with-containers), upgrade every release in the same way, without losing or repeating work. Build the jars of the new release, then run the script with the tag for its images; `--build` makes them:

```bash
./mvnw package -DskipTests
```

```bash
deploy/upgrade.sh 1.2.0 --build
```

It builds the images while the old release works. It then stops the agent workers, which finish their runs first (at most `ASF_WORKER_SHUTDOWN_LIMIT`), and waits until no workflow is open, up to `ASF_UPGRADE_WAIT` (240 seconds, enough to take over the workflow of a control plane that was lost). It stops the control plane, or all of them, and counts again: if a decision of a person opened a workflow just before, it starts the old control plane again, lets it finish, and tries again, three times at most. Then it replaces the control plane, both gateways and execution, and starts the new agent workers. No stage starts while the factory drains, intents are accepted until the control plane stops and wait in the queue after that, and the API is down while the control plane is replaced.

If a workflow stays open, the script ends with an error that names it, and the factory runs on with the old release. From the replacement of the control plane on it does not go back by itself, because the database may have been migrated: read the notes of the release, and go back as they say, by `deploy/upgrade.sh` with the old tag when they allow it.

To a release that changes `config/`, change the files first; the control plane reads them at its start. The notes below say what else a release needs, and apply to the processes started by hand as well.

To the release that can [merge without a person](#merging-without-a-person), replace the control plane. The first start adds tables and columns to four schemas; no workflow has to finish first, as `dbos.application.version` stays the same. Nothing merges until somebody turns it on. To go back, stop automatic merging first, wait a minute and deploy the old release, which ignores the new columns and tables.

To the release with [several control planes](#scaling), use `deploy/upgrade.sh`, or replace the control plane and both gateways. No workflow has to finish first, as `dbos.application.version` stays the same; the first start adds the table `platform.lease`. `ASF_EXECUTOR_ID` can go from `deploy/.env`, where it no longer does anything. Set `ASF_CONTROL_PLANES` only after the upgrade. The script that you scale the agent workers with needs the [new command](#scaling). Events that a release does not know are kept from this release on; the one before it still marks them as delivered. To go back, first [return to one](#scaling) and then deploy the old release, which ignores the table.

To the release with [external tools](#external-tools), replace the control plane first, which adds three tables, then the LLM gateway and the tool gateway, as `deploy/upgrade.sh` does; agent workers need no change. The LLM gateway must be new before the first tool is approved, as the old one puts real values into every call. To go back, withdraw the approvals and release versions without external tools first, then remove the folders of versions that name one: the older control plane does not know these tools and does not start. The tables stay.

To a release with versions of the policy, first check two things. **Work whose definition has no gate, such as `simple@1.0.0`, now waits for people** at the tiers that the policy names, also if it has started already; an installation with one user cannot approve it. Such an installation can write `approvals: { security: 3 }` into its `config/policies/1.0.0/policy.yaml`, and adapt `tests.yaml`, before the first start: then only changes of tier 3 wait, always for a second person. **And `config/risk.yaml` and `ASF_RISK_FILE` are gone**: move rules of your own to `config/policies/1.0.0/policy.yaml`, keep the [mandatory ones](#change-the-policy), adapt `tests.yaml`, and remove the setting, with which the control plane does not start. Give at least one person the [approver role](#approvers) `security`, as only they can change the policy later.

Then replace the control plane only, with `config/policies`. `dbos.application.version` changes, so [open workflows](#open-workflows) must finish first; `deploy/upgrade.sh` waits for that. The first start adds two tables and two columns, publishes the versions and activates the highest one. Work in progress is held to it from its next stage on. The shipped `simple@1.1.0` and later ask the same people as before.

To go back, decide or cancel the open gates of work whose definition has none, as the old release cannot return their changes; this must count 0:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from governance.gate g join work_management.work_item w on w.id = g.work_item_id where g.status = 'OPEN' and (w.workflow_name, w.workflow_version) = ('simple', '1.0.0')"
```

Then finish the open workflows, restore `config/risk.yaml` and deploy the old release. The tables and columns can stay. The old release cannot read the assessments that this one stored, so the list of work items and the risk and pull requests of work assessed since fail until you upgrade again: go back only for as long as you must, or restore the database from a backup made before the upgrade.

To a release with [specifications](#specifications), first tell everybody who submits intents: **each new intent waits for its requester once**, also one from a script. To stay without that, do not deploy `config/workflows/simple-2.0.0.yaml`. Replace the control plane and the agent workers, with the new `config/artifact-types`, `config/agents` and `config/workflows`. The users file may not give anybody the approver role `requester`. No workflow has to finish first, as `dbos.application.version` stays the same. The first start adds two columns, publishes the types, the agents and `simple@2.0.0`, and releases the Analyst. It does not release `tester@1.3.0`: until an operator [does](#release-a-version), with a reason, criteria are shown as not reported. Work that has started keeps its workflow and its agents.

```bash
curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' localhost:8080/agents/tester/releases -d '{"version": "1.3.0", "reason": "Reports on acceptance criteria"}'
```

To go back, let the work on `simple@2.0.0` end or cancel it, as the old release does not know its settings; this must count 0:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from work_management.work_item where status not in ('DONE', 'CANCELLED') and (workflow_name, workflow_version) = ('simple', '2.0.0')"
```

Then release `tester@1.2.0`, remove `config/workflows/simple-2.0.0.yaml`, `config/agents/analyst` and `config/agents/tester/1.3.0`, and deploy the old release. The columns can stay. The old release cannot show the gates of work that had a specification; they come back with the next upgrade.

To a release where workflows can be [edited in the portal](#edit-a-workflow-in-the-portal), replace the control plane only. No workflow has to finish first, as `dbos.application.version` stays the same; the first start adds two tables and three columns. Before it, make sure that no file in `config/workflows` whose version has not been published yet has a last number of 1000 or more, or renumber it. To go back, deploy the old release, which ignores the new tables and columns: projects on a version from the portal keep it, as with a file that is gone, running work finishes, and a version that waits for the end of an iteration is applied only after the next upgrade.

To a release with released agent versions, **a new version on disk no longer gets work at the next restart: a person has to [release](#release-a-version) it**, and removing a folder no longer rolls back. Replace the control plane, with `config/suites`, and see [evaluating agents](#evaluate-agents): a new Coder version needs the task repository. The first start records the highest version of each role as released, so new work gets the same agents as before. No workflow has to finish first, as `dbos.application.version` stays the same. To go back, first remove the folders of versions above the released ones, as the old release gives new work the highest version on disk, and then deploy it.

To a release with review stages and checks, first build the images, `asf/scanner` included, and set `ASF_SANDBOX_SCANNER_IMAGE` for execution (the deployment sets it). Deploy `config/workflows/simple-1.2.0.yaml`, `config/agents/reviewer` and `security`, `config/artifact-types` and `config/quality.yaml` with the control plane. Replace execution first if you replace processes by hand, as it accepts the requests of the previous release. `dbos.application.version` changes, so open workflows must finish first; `deploy/upgrade.sh` waits for that. The first start creates the schema `quality`, adds columns for `exit` and `changes`, and publishes the new types, agents and `simple@1.2.0`. Work in progress keeps its version and finishes without checks. To go back to the old process only, remove `simple-1.2.0.yaml` and restart: new work gets `simple@1.1.0`. To go back to the previous release, work that started with `simple@1.2.0` must be done or cancelled first, as that release would ignore its exit criteria; then finish the open workflows and redeploy it.

To a release with artifacts, deploy all five processes together, as their contracts change together: runs finish with a report that has a schema, and a tool call no longer carries the patch, which the tool gateway fetches once, when it opens the sandbox. Deploy `config/artifact-types` and the new `config/agents` versions (`coder` and `tester` `1.1.0`, which name `produces`) with the control plane. The first start adds the `knowledge` schema and copies the output and the patch of every run, and every imported change, into it as artifacts of the types `legacy-report` and `change-set`; work in progress goes on, and open workflows need not finish, as `dbos.application.version` stays the same. That release still wrote `run.output`, `run.patch` and `imported_change.patch` too, so going back from it is a redeploy of the previous release; a run that finishes while the old release is back writes only those columns. After an upgrade that follows such a rollback, copy what is missing with [scripts/backfill-artifacts.sql](scripts/backfill-artifacts.sql), which skips what is copied already:

```bash
podman exec -i asf-db psql -U asf -d asf < scripts/backfill-artifacts.sql
```

The old columns are dropped in a later release.

To a release that keeps changes byte for byte, deploy all processes together with `deploy/upgrade.sh`, as the calls that carry a patch change together, and `config/artifact-types/change-set/2.0.0.json` with the control plane. There is no database migration, and open workflows need not finish, as `dbos.application.version` stays the same. Change sets stored before stay as they are and are read as `change-set@1.0.0`; new ones are `change-set@2.0.0`, the raw patch. The limit of a change becomes `ASF_MAX_CHANGE_SIZE`, 20 MB by default, for execution and the control plane. `run.patch`, `run.base_commit` and `imported_change` are no longer written. To go back, redeploy the previous release; it cannot read a `change-set@2.0.0`, so work items that stored one since the upgrade must be done or cancelled first. Going back to a release from before artifacts is no longer possible without losing the changes collected since.

To a release with agent versions, deploy all five processes together, as their contracts change together. Before that, move each `config/agents/<role>/prompt.md` and `tools.yaml` to `<role>/1.0.0/`, rename `tools.yaml` to `agent.yaml`, and add the `model` and `effort` that `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` set until now; both variables are gone, and `ASF_AGENTS_DIR` is read by the control plane only. The control plane now also reads `config/model-prices.yaml`; if you start it outside the repository root, set `ASF_MODEL_PRICES_FILE`. The first start adds tables to the database, and records `1.0.0` for the runs and work items that exist. No workflow has to finish first, as `dbos.application.version` stays the same. To go back, restore the database from a backup made before the upgrade. To go back to an earlier agent only, see [releasing a version](#release-a-version).

To a release that governs tool calls, replace the control plane first, which adds two tables, then the tool gateway with `config/agents`, then the agent workers. A new tool gateway cannot admit a call with an older control plane, so no tool would run. With older workers, calls are recorded and limited, but a repeated request is not recognised. No workflow has to finish first, as `dbos.application.version` stays the same. To go back, replace the processes in the opposite order; the older releases ignore the new tables and the new keys of `tools.yaml`.

To a release with context packs, see [context packs](#context-packs): the control plane with `config/agents` first, then the tool gateway, then the agent workers.

To a release that keeps long model calls alive, no order is needed; see [proxies between agent workers and the LLM gateway](#proxies-between-agent-workers-and-the-llm-gateway).

To a release that shortens long conversations, see [long conversations](#long-conversations): the LLM gateway first, then the agent workers.

To a release where people sign in to the portal with a password, [set one](#keys-and-users) for each of them with the script of that release, then replace the control plane. An API token no longer starts a session, and everybody signs in again. To go back, remove the lines `password:` from the users file first: the older release does not start with them.

To a release with the dashboard, replace the control plane only. No workflow has to finish first, as `dbos.application.version` stays the same; the first start adds an index to the audit journal and a column to the change sets. The figures cover the time before the upgrade as far as the journal reaches. Pull requests that were merged before it count as unknown in the acceptance, unless feedback had made commits of people known. To go back, deploy the old release, which ignores both; what is merged meanwhile is unknown later too.

To a release with the web portal, replace the control plane only. No workflow has to finish first, as `dbos.application.version` stays the same; the first start adds the schema `portal` and two indexes. If others than this machine use the factory, check that `ASF_PUBLIC_URL` is its `https` address. To go back, deploy the old release, which ignores the schema; links to the portal in pull requests that were opened meanwhile then lead nowhere.

To a release that redacts model traffic, see [redaction](#redaction): the control plane first, the gateway and workers while no run is active.

To a release with observability, no order is needed and no workflow has to finish first, as `dbos.application.version` stays the same. Each process now also listens on a [health port](#health), 9080 to 9084: make sure these are free. More than one agent worker on a machine now needs an `ASF_MANAGEMENT_PORT` for each. The control plane adds one column to its database. Runs that are being worked on during the upgrade have no span for that attempt. To go back, replace the processes; the old release ignores the column and the new events.

To a release with risk tiers and gates, let the old control plane [finish its open workflows](#open-workflows), as `dbos.application.version` changes. Then deploy the rules (`config/risk.yaml` in that release) and `config/workflows` with the control plane, [add approvers](#approvers) to the users file and replace the control plane. Replace the agent workers and `config/agents` after it: an older control plane would lose the risk that newer workers claim, while older workers work with a newer control plane and claim none. New work follows `simple@1.1.0` and its risky changes wait for people; to stay without gates, do not deploy `simple-1.1.0.yaml`. Work items from before the upgrade finish with `simple@1.0.0`, without gates.

To go back, every unfinished work item must follow `simple@1.0.0`, because the old release passes every gate and does not know `AWAITING_APPROVAL`; let the others end or cancel them until the count below is 0. Then finish the open workflows, remove `config/workflows/simple-1.1.0.yaml` and the `approves` entries of the users file, which the old release refuses, and replace the agent workers with `config/agents`, then the control plane. The old release ignores what was added to the database.

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from work_management.work_item where status not in ('DONE', 'CANCELLED') and (workflow_name, workflow_version) <> ('simple', '1.0.0')"
```

To a release with authentication, create the [keys and users](#keys-and-users) first; a process does not start without what it needs. Upgrade the callers before their receivers, as an old receiver ignores the tokens: agent workers, tool gateway, LLM gateway, control plane, execution. From the upgrade of the control plane on, people and systems need their API token, and `requester` in the body of an intent is ignored. No workflow has to finish first, as the database and `dbos.application.version` stay the same. To go back, replace the processes in the opposite order: the old releases ignore tokens, keys and users, but need `requester` in the body again.

To a release that reviews pull requests of people, see [reviews](#review-a-pull-request-of-a-person).

To a release with the audit trail, see [audit trail](#audit-trail): replace the control plane only.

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

To a release with [tasks that run in parallel](#tasks-that-run-in-parallel), replace execution first, then the tool gateway, then the control plane with `config/artifact-types`, `config/agents` and `config/workflows`: each accepts what the older ones send. The agent workers can stay. No workflow has to finish first, as `dbos.application.version` stays the same. The first start adds three tables and some columns, publishes `planned@1.0.0` with the types that it needs, and releases the Planner. **New work follows the same workflow as before** until somebody chooses `planned@1.0.0`. An installation without the Analyst must leave out `planned-1.0.0.yaml`, which names it.

To go back, let projects choose another workflow, and let the work on `planned@1.0.0` end or cancel it, as the old release does not know its settings; this must count 0:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from work_management.work_item where status not in ('DONE', 'CANCELLED') and workflow_name = 'planned'"
```

Then remove `config/workflows/planned-1.0.0.yaml`, `config/agents/planner`, `config/artifact-types/plan` and `config/artifact-types/task-change-set`, and deploy the old release. The tables and columns can stay.

To a release that [publishes agent versions without a folder](#publish-a-version-without-a-folder), replace the control plane only. No workflow has to finish first, as `dbos.application.version` stays the same. The first start adds nullable columns, and all versions count as from folders. Run times are kept from then on, so a [comparison](#see-how-versions-do) leaves out earlier runs. It does not start with a **new** folder whose last number is 1000 or more; one that was published before keeps working.

To go back, first decline the versions that wait for approval, and release none that was declined: the old release does not know approval and would let anybody release them. This lists them:

```bash
podman exec asf-db psql -U asf -d asf -c "select role, version, approval from agent_execution.agent_version where approval in ('WAITING', 'DECLINED')"
```

Then deploy the old release. The columns can stay. Versions without a folder stay published there, and work and releases go on with them.

To a release with [canaries](#try-a-version-on-part-of-the-work), replace the control plane, and then the agent workers: they say when an agent asks people something, which must not count against a canary. Until they are replaced, such an answer counts as a failure, so start no canary before. No workflow has to finish first, as `dbos.application.version` stays the same. The first start adds a table and nullable columns. **Nothing changes until somebody starts a canary.** To go back, withdraw running canaries and replace the control plane; the table and columns can stay, and the old release ignores what newer workers add. Work items that got a canary keep its version.

To a release with [requirements](#requirements-and-backlog) and [iterations](#iterations), replace the control plane only, with `config/workflows`, `config/agents` and `config/artifact-types`. No workflow has to finish first, as `dbos.application.version` stays the same. The first start adds tables and nullable columns, publishes `standard@1.1.0` and `scope-proposal@1.0.0`, and releases the Iteration Planner. **Nothing changes until somebody uses them**: projects have continuous flow and empty backlogs. With `ASF_WORKFLOW=standard`, new work of the default project follows `standard@1.1.0`, which has the same stages as `1.0.0`.

To go back, close the active iteration, and let projects choose a workflow version without `iterations`. Wait until no proposal runs, as the old release would take it for a run of a work item; this must count 0:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from agent_execution.run where purpose = 'PROPOSAL' and status in ('QUEUED', 'RUNNING')"
```

Then remove `config/workflows/standard-1.1.0.yaml`, `config/agents/iteration-planner` and `config/artifact-types/scope-proposal`, and deploy the old release. It ignores the tables and columns: work items of requirements finish as ordinary ones, and those that wait for others do not start.

To the release that isolates sandboxes, set up the host first: step 3 of [Deploy with containers](#deploy-with-containers). Then change `ASF_CONTAINER_SOCKET` in `deploy/.env` to `$XDG_RUNTIME_DIR/asf/sandboxes.sock` (write the path out), run `deploy/prepare.sh`, which checks it, and then `deploy/upgrade.sh`. A host that skipped this gets an execution process that refuses every sandbox. Processes started by hand need gVisor or `ASF_SANDBOX_ISOLATION=shared-kernel`. To go back, deploy the old release; it ignores the settings and works with either socket. No data changes.

To a release with [projects](#projects), replace the control plane only, with `config/policies` and `config/workflows`. No workflow has to finish first, as `dbos.application.version` stays the same. The first start adds six tables and three columns, and publishes the policy `1.1.0` and `standard@1.0.0`. **Nothing changes until you set up a project**: all work is in the default project, and the active policy stays. An installation without the Analyst must leave out `standard-1.0.0.yaml`, which names it. For projects, compare and activate `1.1.0`, whose rules are those of `1.0.0`.

**Going back shows all work to every user**, because the old release knows no projects. Before that, remove users who must not see everything. The old release also applies no risk class and no approvals or budgets of a project, and lets whoever has a role approve. Then deploy it with its own `config/`: it does not start with the `description` of a workflow, nor with the `risk-classes` of a policy. The tables and columns can stay. Projects apply again after the next upgrade, and what was submitted meanwhile is in the default project.

### Open workflows

A release that changes the steps of a workflow has a new `dbos.application.version`, and the control plane does not continue workflows that another version started. Before you replace it, let the old control plane run until this counts 0, which takes well under a second once no new events arrive; blocked and paused work has no open workflow:

```bash
podman exec asf-db psql -U asf -d asf -c "select count(*) from dbos.workflow_status where status in ('PENDING', 'ENQUEUED')"
```

## Observability

Each process writes the trace and span ID into its log lines. Traces and metrics leave it only when `ASF_OTLP_ENDPOINT` names a collector that you run: the base URL of an OTLP receiver over HTTP, such as `http://localhost:4318`. Each process appends `/v1/traces` and `/v1/metrics` to it. Without the variable nothing is exported and no connection is made. Logs stay where they are. Set it for each process:

```bash
export ASF_OTLP_ENDPOINT=http://localhost:4318
```

### Traces

Each run has one trace, with all its attempts, from every process that works on it. Its trace ID is the ID of the run without the hyphens. Every span names its work item (`asf.work_item.id`), run, stage and agent role, so searching for a work item finds all its runs.

```
run                      written by the control plane when the run ends
+-- attempt              written when the attempt ends: a result, a lost lease or a cancel
    +-- claim run        control plane
    +-- agent loop       agent worker
    |   +-- model call   -> LLM gateway: chat <model>, with tokens and cost
    |   +-- tool call    -> tool gateway -> execution: sandbox command
    +-- report result    control plane, which collects the changes
```

While a run is going on, its trace has no root yet. Workflow transitions, delivery and the checks of pull requests have short traces of their own, which name the work item too. One trace does not cover the whole life of a work item: the time it waits is in the metrics.

Spans hold names, IDs, sizes, durations, token counts and statuses, and never prompts, answers, file content, command output or tokens. Of a failure only the type of the exception is exported. No setting turns content on.

### Metrics

The control plane publishes these, counted as the changes happen. No label names a work item or run; for those, see [usage and cost](#usage-and-cost).

| Metric | Type | Labels |
| --- | --- | --- |
| `asf.work_item.finished` | counter | `repository`, `workflow`, `outcome` (`done`, `cancelled`) |
| `asf.work_item.lead_time` | histogram, from the intent to the end | `repository`, `workflow`, `outcome` |
| `asf.work_item.cost` | histogram, USD | `repository`, `workflow`, `outcome` |
| `asf.work_item.rework_rounds` | counter, each round as it starts | `repository`, `workflow`, `cause` (`defects`, `requested_changes`, `review`, `checks`, `conflict`) |
| `asf.work_item.blocked` | counter | `repository`, `reason` (`stage`, `delivery`, `checks`) |
| `asf.work_item.in_status` | gauge, read when exported | `status` |
| `asf.run.finished` | counter | `role`, `status` (`succeeded`, `defects_found`, `failed`) |
| `asf.run.attempts` | histogram | `role` |
| `asf.model.cost` | counter, USD | `role`, `model` |
| `asf.gate.wait` | histogram, from opening to decision | `stage`, `decision` (`approved`, `changes_requested`) |
| `asf.notification.sent`, `asf.notification.failed` | counter of [chat messages](#notifications-in-slack) | `kind` (`gate`, `blocked`, `budget`, `result`, `broken_branch`) |
| `asf.notification.connected` | gauge: 1 while the connection to Slack stands; only with Slack set up | |
| `asf.issue.started` | counter of work that a label of an [issue](#work-from-issues) started | `repository` |
| `asf.issue.refused` | counter of labels that started nothing | `repository`, `reason` (`not_allowed`, `iteration_required`, `edited`) |
| `asf.issue.comment_failed` | counter of comments that could not be posted or changed | `repository` |

Your monitoring tool computes the two failure rates:

- **Work items that ended cancelled:** `asf.work_item.finished` with `outcome="cancelled"`, over all `asf.work_item.finished`.
- **Runs that failed after their last attempt:** `asf.run.finished` with `status="failed"`, over all `asf.run.finished`. Cancelled runs are in neither.

A blocked work item is not counted as a failure: it is not over, and people often unblock it. The average of rework rounds is `asf.work_item.rework_rounds` over the finished work items. Work that finished before this release is not in the metrics. Counters count from the start of the control plane, as usual for OTLP, and each replica publishes what it saw itself, so add them up; the gauge is the same on each replica.

### Health

Each process reports whether it is alive and whether it is ready to work, on a port of its own, without authentication. It answers with the status only, never its parts, and serves nothing else there. On the API port, health needs a token like everything else and is refused.

```bash
curl localhost:9080/actuator/health/liveness
```

```bash
curl localhost:9080/actuator/health/readiness
```

The answer is `{"status":"UP"}` with 200, or `DOWN` or `OUT_OF_SERVICE` with 503.

| Process | Port | Ready when |
| --- | --- | --- |
| Control plane | 9080 | It has started, workflows included, and the database answers |
| LLM gateway | 9081 | It found Claude credentials and the control plane answers. It does not call Claude, so it cannot tell whether Claude accepts them |
| Tool gateway | 9082 | The control plane and the execution process answer |
| Execution | 9083 | The container tool answers |
| Agent worker | 9084 | The control plane answers |

`ASF_MANAGEMENT_PORT` changes the port of a process, so set it for one process only. A second process of a kind on the same machine, such as another agent worker, needs a port of its own, or it does not start. The health port listens on `ASF_BIND_ADDRESS` like the API, without TLS unless you set `MANAGEMENT_SERVER_SSL_CERTIFICATE` and its key (the agent worker: `SERVER_SSL_CERTIFICATE`).

## Configuration

Every call is authenticated with [keys and API tokens](#keys-and-users), and the processes listen only on the local machine by default. What each agent may do is in the `agent.yaml` of its [versions](#agents).

| Variable | Process | Default | Purpose |
| --- | --- | --- | --- |
| `ASF_DB_URL`, `ASF_DB_USER`, `ASF_DB_PASSWORD` | Control plane | local `asf` database | PostgreSQL connection |
| `ASF_EXECUTOR_ID` | Control plane | `HOSTNAME`, or `local` | The name under which DBOS keeps the open workflows of this process, which it recovers when it starts again. Rarely needed: the workflows of a control plane that does not come back are [taken over](#transitions-that-failed) by any other |
| `ASF_RUN_LEASE` | Control plane | `60s` | How long a run waits for a silent worker before another one takes it |
| `ASF_WORK_ITEM_BUDGET_USD`, `ASF_RUN_BUDGET_USD` | Control plane | `40`, `6` | Default [budgets](#budgets) of a work item and of each of its runs, above zero |
| `ASF_OUTBOX_RETENTION` | Control plane | `30d` | How long [delivered events](#events-that-could-not-be-delivered) are kept, above zero |
| `ASF_TRANSCRIPT_RETENTION` | Control plane | `90d` | How long after its work item ended a [transcript](#transcripts) is kept, above zero |
| `ASF_WORKFLOWS_DIR` | Control plane | `config/workflows` | [Workflow definitions](#change-the-workflow), read at startup |
| `ASF_WORKFLOW` | Control plane | `simple` | The workflow that intents follow |
| `ASF_DIAGNOSIS_WORKFLOW` | Control plane | `diagnosis` | The workflow that [diagnoses of failed builds](#diagnose-a-failed-build) follow |
| `ASF_INCIDENT_WORKFLOW` | Control plane | `incident` | The workflow that analyses of incidents follow |
| `ASF_INCIDENTS_MAX_OPEN` | Control plane | `5` | How many incidents of one repository are analysed at a time |
| `ASF_RUNBOOKS_DIR` | Control plane | `config/runbooks` | The runbooks that the factory publishes at start |
| `ASF_REVIEW_WORKFLOW` | Control plane | `review` | The workflow that [reviews of pull requests](#review-a-pull-request-of-a-person) follow |
| `ASF_TESTS_WORKFLOW` | Control plane | `tests` | The workflow that [requests for tests](#raise-the-test-coverage-of-a-path) follow |
| `ASF_QUALITY_FILE` | Control plane | `config/quality.yaml` | The policy of the [checks of a change](#checks-of-a-change), read at startup |
| `ASF_SUITES_DIR` | Control plane | `config/suites` | The [suites](#evaluate-agents) of agent evaluations, read at startup |
| `ASF_EVALUATION_PARALLELISM` | Control plane | `2` | How many runs of [evaluations](#evaluate-agents) are queued or worked on at a time, at least 1 |
| `ASF_CANARY_SWEEP_INTERVAL` | Control plane | `1m` | How often [canaries](#try-a-version-on-part-of-the-work) are judged, above zero |
| `ASF_CANARY_MIN_WORK_ITEMS` | Control plane | `10` | How many work items of a canary must count before it can fall back by itself, at least 1 |
| `ASF_CANARY_MAX_BLOCKED` | Control plane | `40` | The percentage of its work items above which a canary falls back when they were blocked, 0 to 100 |
| `ASF_CANARY_MAX_FAILED_RUNS` | Control plane | `30` | The percentage of its runs above which a canary falls back when they failed, 0 to 100 |
| `ASF_ITERATION_SWEEP_INTERVAL` | Control plane | `1m` | How often active iterations whose time is over are moved into review, above zero |
| `ASF_EVALUATION_SWEEP_INTERVAL` | Control plane | `2s` | How often evaluations are moved on, above zero |
| `ASF_VERIFICATION_PARALLELISM` | Control plane | `2` | How many verifications run at a time |
| `ASF_MERGE_PARALLELISM` | Control plane | `2` | How many merges of [tasks](#tasks-that-run-in-parallel) run at a time, at least 1 |
| `ASF_MERGE_LEASE` | Control plane | `5m` | How long a merge may take before another attempt takes over, above zero |
| `ASF_SANDBOX_SCANNER_IMAGE` | Execution | none | The [scanner image](#the-scanner-image); without it scans are rejected |
| `ASF_POLICIES_DIR` | Control plane | `config/policies` | The versions of the [policy](#risk-tiers), read at startup |
| `ASF_LLM_MAX_OUTPUT_TOKENS` | LLM gateway | `64000` | Longest answer to one model call |
| `ASF_LLM_COMPACT_AT_TOKENS` | LLM gateway | `150000` | Size of a conversation at which it is [summarised](#long-conversations); `0` turns that off |
| `ASF_LLM_HEARTBEAT_INTERVAL` | LLM gateway | `10s` | How often a worker that waits for a [long answer](#proxies-between-agent-workers-and-the-llm-gateway) is sent something; above zero, at most `15s` |
| `ASF_LLM_REDACT_PERSONAL_DATA` | LLM gateway | empty | [Personal data](#redaction) to redact besides secrets: `email`, `iban`, `payment-card`, comma-separated |
| `ASF_MODEL_PRICES_FILE` | LLM gateway, control plane | `config/model-prices.yaml` | [Prices](#usage-and-cost) of the models, read at startup |
| `ASF_LLM_GATEWAY_PORT` | LLM gateway | `8081` | Port |
| `ASF_TOOL_GATEWAY_PORT`, `ASF_EXECUTION_PORT` | Tool gateway, execution | `8082`, `8083` | Ports |
| `ASF_CONTAINER_CLI` | Execution | `docker` | `docker` or `podman` |
| `ASF_REPOSITORIES_FILE` | Execution, control plane | `config/repositories.yaml` | The repositories that agents may work on; the control plane reads only `github` and `base` |
| `ASF_GITHUB_APP_ID`, `ASF_GITHUB_APP_KEY_FILE` | Control plane | none | The GitHub App of the [pull requests](#pull-requests) and its private key; needed once a repository has `github` |
| `ASF_GITHUB_API_URL`, `ASF_GITHUB_URL` | Control plane | `https://api.github.com`, `https://github.com` | Where GitHub is; change them for GitHub Enterprise |
| `ASF_ISSUE_REPORT_INTERVAL` | Control plane | `15s` | How often the comments in [issues](#work-from-issues) are brought up to date |
| `ASF_GITHUB_POLL_INTERVAL` | Control plane | `PT2M` | How often the open pull requests are looked at, at least `PT30S` ([review](#review-on-github)) |
| `ASF_FEEDBACK_MAX_CHARS` | Control plane | `32000` | The most characters of reviews, check output and conflicts that one round of feedback sends to the agents |
| `ASF_AUTOMATIC_MERGE_MAX_WAITING_REVIEWS` | Control plane | `10` | How many reviews of [merged changes](#merging-without-a-person) of a project may wait before no more of it merges, at least 1 |
| `ASF_PUBLIC_URL` | Control plane | none | The address of the factory, for the link in a pull request; without it the pull request names the work item only. With an `https` address the cookie of the [portal](#web-portal) is sent over `https` only |
| `ASF_PORTAL_DIR` | Control plane | none | The directory of the built [portal](#web-portal), read at startup; without it only the API is served |
| `ASF_PORTAL_SESSION` | Control plane | `12h` | How long somebody stays signed in to the [portal](#web-portal), at least `1s` |
| `ASF_SLACK_BOT_TOKEN_FILE`, `ASF_SLACK_APP_TOKEN_FILE` | Control plane | none | The files with the two tokens of the [Slack app](#notifications-in-slack); both or neither. With them `ASF_PUBLIC_URL` and `ASF_PORTAL_DIR` are needed |
| `ASF_GATE_REMINDER` | Control plane | `24h` | How long a gate is open until a [reminder](#notifications-in-slack), at least `1m`; after twice that the operators are told |
| `ASF_SLACK_API_URL` | Control plane | `https://slack.com/api/` | For tests: another host than Slack's only on this machine |
| `ASF_SANDBOX_ISOLATION` | Execution | `own-kernel` | `own-kernel`: each sandbox has a [kernel of its own](#isolate-sandboxes) or does not start; `shared-kernel`: ordinary containers, for development |
| `ASF_SANDBOX_RUNTIME` | Execution | `runsc` | The runtime that isolates; `asf-runsc` with rootless Podman |
| `ASF_SANDBOX_MEMORY`, `ASF_SANDBOX_CPUS` | Execution | `4g`, `2` | Limits per sandbox; its files are in memory and count towards the limit |
| `ASF_MAX_CHANGE_SIZE` | Execution, control plane | `20MB` | The largest [change](#artifacts), from `1KB` to `100MB`; set both processes alike |
| `ASF_MAX_MODEL_CALLS` | Agent worker | `100` | Ends a run that takes too many steps |
| `ASF_CONTROL_PLANE_URL` | Agent worker, tool gateway, LLM gateway | local port | Where to find the control plane |
| `ASF_LLM_GATEWAY_URL`, `ASF_TOOL_GATEWAY_URL` | Agent worker | local ports | Where to find the gateways |
| `ASF_EXECUTION_URL` | Control plane, tool gateway | local port | Where to find the execution process |
| `ASF_AGENTS_DIR` | Control plane | `config/agents` | [Agent definitions](#agents), read at startup |
| `ASF_ARTIFACT_TYPES_DIR` | Control plane | `config/artifact-types` | The schemas of the [artifact types](#artifacts), read at startup |
| `ASF_WORKER_CONCURRENCY` | Agent worker | `4` | Runs performed at the same time |
| `ASF_WORKER_SHUTDOWN_LIMIT` | Agent worker | `1h` | How long a worker that is stopped (SIGTERM) waits for its runs, taking no new one, before it interrupts them; an interrupted run is left to another attempt. Must be above zero |
| `ASF_WORKER_SHUTDOWN_TIMEOUT` | Agent worker | `65m` | Limit of Spring for the shutdown of the worker; must be longer than `ASF_WORKER_SHUTDOWN_LIMIT`, or the worker does not start |
| `ASF_BIND_ADDRESS` | All | `127.0.0.1` | Address to listen on; [TLS](#between-machines) is needed beyond the local machine |
| `ASF_SERVICE_KEY_FILE` | All except execution | `.asf/keys/<service>.key` | [Private key](#keys-and-users) with which the process signs its calls |
| `ASF_SERVICE_PUBLIC_KEYS_DIR` | Control plane, LLM gateway, execution | `.asf/public-keys` | Public keys of the callers, `<service>.pub` |
| `ASF_MANAGEMENT_PORT` | All | `9080` to `9084` | [Health port](#health) of the process |
| `ASF_OTLP_ENDPOINT` | All | none | Collector that receives traces and metrics ([observability](#observability)) |
| `ASF_USERS_FILE` | Control plane | `.asf/users.yaml` | The users of the public API, their roles and [approver roles](#approvers) |
