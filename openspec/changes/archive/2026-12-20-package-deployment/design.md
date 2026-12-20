# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- Sandboxes are driven through the command line of Podman (the execution image has the docker command line, which Podman's socket answers), on the machine of the execution process. Files reach them through `exec` and `tar`, not through mounts.
- Only agent workers claim runs. On shutdown, `WorkerPool` interrupts them, and the run waits for its lease to expire. Losing the tools in the middle of a run costs an attempt too.
- Workflows are short: they perform one transition and end. A new `dbos.application.version` does not continue those of an older one.
- A control plane recovers the workflows of its own executor ID when it starts.
- The LLM gateway keeps usage that is not yet reported in memory, and asks for the budget of a run only when none of that run waits.
- Some past releases had to replace all five processes together, or could be deployed only while no run was active.

## Goals / Non-Goals

**Goals:**

- One upgrade procedure for every kind of release.
- No new state and no new endpoint for upgrades.

**Non-Goals:**

- Upgrades without a pause. No stage starts while the factory drains, and the API is down while the control plane is replaced.
- Surviving the loss of the host.
- Stronger isolation of sandboxes than today.
- Docker. Only rootless Podman is supported and tested.
- A registry for the images. They are built where they run.

## Decisions

### Compose on one host, with rootless Podman

```
 host
 +-----------------------------------------------------+
 |  postgres x1 <--- control plane x1 ---> GitHub      |
 |                     ^    |                          |
 |                     |    v                          |
 |  worker xN ---------+  execution x1 ----------------+--> container socket
 |    |  |                  ^                          |    (sandboxes)
 |    |  +--> tool gateway x1                          |
 |    +-----> LLM gateway x1 --------------------------+--> Claude
 +-----------------------------------------------------+
   Both gateways also call the control plane.
```

A sandbox exists only on the host of its execution process, so a second host would add little today.

The tool is `podman-compose`, without pods: a pod would put all processes in one network namespace, and the networks would keep nothing apart.

*Alternative:* Kubernetes from the start. Its execution pod would need the container socket of a node, or the adapter that `isolate-sandboxes-with-microvms` brings.

### Only the workers are scaled

They hold the runs, so their number and `ASF_WORKER_CONCURRENCY` set the capacity. The memory of the host is the limit: each sandbox may use `ASF_SANDBOX_MEMORY`, 4 GB by default.

A second LLM gateway would not see usage that waits in the first one, so a run could exceed its budget. The tool gateway holds no state but is not a bottleneck. One control plane is enough on one host, because the restart policy starts it again and it keeps its executor ID; see `replicate-control-plane` for more.

### Stopping the workers is the drain

Only workers claim runs, so a factory whose workers have finished is at rest. `WorkerPool.stop` sets `running` to false, waits for its loops up to `asf.worker.shutdown-limit` (`ASF_WORKER_SHUTDOWN_LIMIT`, `1h`), and only then interrupts what is left. Leases are renewed meanwhile, as that happens in the same loops. A loop that waits for its next poll ends at once.

Two limits outside the pool must be longer, or they cut it short: `spring.lifecycle.timeout-per-shutdown-phase` and `stop_grace_period` in Compose. The pool implements `stop(Runnable)`, so that waiting does not block the other beans of its phase, and its executor is closed only afterwards.

A run that waits for tools that do not open has no limit of its own; the shutdown limit ends it.

*Alternative:* a switch in the control plane that stops claims. It needs state, an endpoint, an access rule and an audit entry, and somebody to switch it back.

*Alternative:* not counting an attempt that a shutdown ended. The number of the attempt names its sandbox and token, and the work would still be repeated and paid for again.

### One upgrade procedure

`deploy/upgrade.sh`:

1. Build or load the new images, while the old release works.
2. Stop the agent workers and wait for them.
3. Wait until no workflow is open, at most two minutes.
4. Stop the control plane and count again. If a workflow was opened in between, start the old one again, and go back to step 3, three times at most.
5. Replace the control plane, both gateways and the execution process, and wait until they are ready.
6. Start the new agent workers.

If steps 2 to 4 fail, the script starts the old workers again and names what is open. From step 5 on it does not go back by itself, because the database may have been migrated: it stops and points to the notes of the release.

This replaces everything together, so it also covers releases that change contracts between processes. Intents are accepted until step 4 and wait in the queue.

### Images

One `Containerfile` in `deploy/` with the module as an argument, on a JRE 25 base image that is pinned by digest. It copies a jar that `./mvnw package` built, because `commons-core` is only in the local Maven repository. It runs as a user without privileges and sets `LANG=C.UTF-8`, which the execution process requires. The image of the execution process adds Git, `tar` and the command line of the container tool.

Agent versions, workflows, artifact types, the price list and the risk rules are mounted from `config/`, as operators change them without a new image.

*Alternative:* build Maven inside the image. It would have to build `commons` as well, and would lose the cache of the machine.

### The container socket

Only the execution process gets it. Who holds it can start any container, so it equals the account that owns it: with rootless Podman that is the user, with no more rights than the operator has. Docker, where the socket would equal root on the host, is therefore not supported. Sandboxes are siblings of the execution container, so they survive its restart.

### Secrets

Each service mounts only its own private key, the public keys of its callers, and what else it alone needs, read-only. Values that a process reads only from its environment (the database password, the Claude credentials) come from an environment file of that service, never from one that all share.

### Networks

| Network | Members | Internet |
| --- | --- | --- |
| `data` | PostgreSQL, control plane | no |
| `agents` | agent workers, both gateways, control plane | no |
| `sandboxes` | tool gateway, control plane, execution | no |
| one `egress-*` each | control plane, LLM gateway, execution | yes |

The control plane needs the internet for GitHub, and execution to clone. Each has an egress network of its own, so that they do not meet there. The API is published on `127.0.0.1:8080`; health ports are not published.

Processes that share a network can reach each other in both directions; there the authentication of every call decides. A collector for traces and metrics (`ASF_OTLP_ENDPOINT`) must join `agents` and `sandboxes`, as the workers and the tool gateway have no way out.

Inside, the processes talk HTTP without TLS and listen on all addresses of their container, so each logs its warning about that. The networks never leave the host. To offer the API to other machines, put a proxy that ends TLS in front of it.

### Repositories on the host

A repository given as a local path must be visible to the execution process. Its directory is mounted read-only at the same path, so `config/repositories.yaml` stays the same.

### Tests

`UpgradeIT` starts the deployment from the images, with `FakeClaude` in place of the API, submits intents, runs `upgrade.sh` to images with another tag, and checks attempts, outcomes, network access and the environment of each container. It needs images, so it has its own Maven profile and runs nightly on Podman, like `RecoveryIT`. The drain itself is tested in `DeliveryIT` on every build.

## Risks / Trade-offs

- [One hour is a guess; nobody has measured how long real runs take] → It is a setting. A run beyond it costs one attempt, as a crash does today.
- [A lease expires while the control plane is down] → The procedure stops the workers first, so no lease is open.
- [An upgrade takes up to the limit, and nothing new starts meanwhile] → Runs wait in the queue; the limit can be lowered for urgent upgrades.
- [A crash of the control plane during a run still makes tool calls fail] → As today, the run may lose an attempt.
- [Key files are readable only by their owner, and rootless containers map users] → The processes run with the user ID of the owner (`keep-id`); task 2.3 verifies it.
- [`podman-compose` differs from Compose: it neither replaces a container whose image changed nor removes one that others depend on] → `upgrade.sh` removes the containers itself, and `UpgradeIT` runs on Podman nightly.

## Migration Plan

1. The release that brings this change still meets old workers that drop their runs when they stop. Upgrade to it when no run is active, or accept a further attempt for those that are.
2. Create a dump of the database and restore it in the new one, or point `ASF_DB_URL` to the existing database.
3. Keep `ASF_EXECUTOR_ID` as it was, or stop the old control plane only when no workflow is open.

To go back, stop the deployment and start the jars against the same database. No schema changes.
