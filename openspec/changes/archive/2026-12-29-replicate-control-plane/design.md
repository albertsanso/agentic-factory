# Design

## Context

See [proposal.md](proposal.md) for the motivation. Most of the control plane is ready for replicas already: state is in PostgreSQL, sessions included, and what takes long is claimed with a lease or under a lock (runs, merges, verifications, trials, previews, notices, sandbox removals). This is what is left:

| Where | With two replicas today |
| --- | --- |
| Open DBOS workflows | Recovered only by a process with the same executor ID, when it starts |
| `OutboxRelay` | Delivers an event of an unknown type to nobody and marks it as delivered |
| `PullRequestPoller` | Each replica asks GitHub about every pull request |
| Publishing at startup | Reads, then inserts. Policies and workflow definitions have no `on conflict`, so of two simultaneous first starts one fails |
| `ASF_EXECUTOR_ID` in Compose | The same for every container of the service |
| Port 8080 in Compose | Published by the service itself, which only one container can do |
| `ASF_CONTROL_PLANE_URL` | One address, without another to try |

What DBOS 1.4.0 does, read in its sources:

- `resumeWorkflows` sets an open workflow to `ENQUEUED` on the internal queue, which every process polls for its own `dbos.application.version`. It leaves finished workflows alone.
- Each execution holds a token (`owner_xid`). A resume clears it, and every later checkpoint of the old execution is refused. So a workflow that is taken over by mistake is safe, as long as its steps are idempotent, which is already a rule here.
- A resume sets `recovery_attempts` to 0. The limit of DBOS therefore never ends a workflow that is resumed again and again.
- `started_at_epoch_ms` is empty for a workflow that was started directly, as ours are, and set only when it is claimed from a queue. The filter `dequeuedBefore` would miss exactly the workflows of a lost replica.

## Goals / Non-Goals

**Goals:**

- Losing a replica needs no person and no list of replicas.
- One control plane works as before, with no new process.

**Non-Goals:**

- Upgrades without a pause. `upgrade.sh` still stops every control plane before it starts a new one: migrations, `ddl-auto: validate` and the contracts between processes do not allow two releases side by side. Unknown events are kept all the same, for operators who do not use the script and for going back.
- Surviving the loss of the only host or of the database.
- More LLM gateways or execution processes. The first keeps usage in memory, the second its sandboxes.

## Decisions

### 1. A sweep takes over what has been open for too long

```
 replica A            PostgreSQL                 replica B
 starts workflow ---> PENDING, owner a
 dies                 ...2 min...
                      ENQUEUED, no owner  <----- sweep: resume
                      PENDING, owner b    <----- queue: claim, replay steps
                      SUCCESS             <----- done
 (A was only slow)
 next checkpoint ---> refused: a is not the owner
```

`AbandonedTransitions` in `asf-orchestrator-dbos` lists the `PENDING` workflows of its own application version that were created before the limit (`withEndTime`), and keeps those whose `startedAt`, or `createdAt` if that is empty, is older than `asf.transitions.abandoned-after` (2 minutes). It resumes them. A transition takes less than a second, and the pauses between the five attempts of a step add up to about 15 seconds. The sweep runs every 15 seconds at a fixed rate, so not on the thread of the relay, and under the lease of decision 3.

Workflows of another application version are only logged: this release cannot finish them, and `upgrade.sh` does not leave any.

*Alternative:* replicas with a heartbeat, and recovery by executor ID. It finds a loss sooner, but needs a table of replicas, and the call for it (`recoverPendingWorkflows`) is not public API. It also misses a workflow that hangs in a living replica.

*Alternative:* DBOS Conductor. It is paid, and one more service.

### 2. At most five takeovers

As a resume resets the counter of DBOS, the sweep counts by itself, in an attribute of the workflow (`updateWorkflowAttributes`), written before the resume. After the fifth takeover it cancels the workflow and logs an error. `FailedTransitions` then lists `CANCELLED` too; nothing else cancels workflows. A retry forks the workflow as for the others, and from the start if no step failed.

The recovery at startup stays as it is, with the limit of DBOS.

Tried with two DBOS instances on one PostgreSQL (task 1.1): the resumed workflow finishes, the first execution cannot record its step (`DBOSWorkflowExecutionConflictException`, which DBOS turns into waiting for the outcome), the attributes survive the resume, and a cancelled workflow can be forked. Two things follow that were not expected:

- **A fork copies the attributes.** A retry of a workflow that was given up would begin with all its takeovers used up. The attribute therefore names the workflow that it counts for, and a count for another workflow is none.
- **The slow replica may claim the workflow itself**, as it polls the queue like every other one. The token protects this case in the same way.

### 3. A lease for work that one replica should do

`Lease` in `asf-platform-messaging`, with the table `platform.lease (name, holder, held_until)`. `hold(name, duration)` is one upsert that succeeds if the lease is free, expired or already held by this process, by the time of the database. The holder is a random ID of the process.

- **`pull-requests`:** `PullRequestPoller` asks before each round and again before each pull request, for twice the polling interval, at least a minute. The holder keeps it, so the ETags that it has cached stay useful. A replica that loses it stops its round.
- **`watched-branches`:** the same for `BuildWatchPoller`, which came with `triage-builds` and asks GitHub about each watched branch.
- **`abandoned-transitions`:** for one minute.

An orderly stop releases the leases of the process, so that a restart does not leave the pull requests alone for up to twice the interval. After a crash they expire.

A lease only saves work. If two replicas both act for a moment, the lock on each change set and the token of DBOS keep the result right.

The other sweeps need none: their rows are locked, skipped or read again before a change.

*Alternative:* an advisory lock held as long as the process lives. It costs a connection each, and a connection pool can lose it unnoticed.

### 4. The relay asks only for types that it knows

The query of `OutboxRelay` gets `type = any(<known types>)`, so unknown events neither fill a batch nor count attempts. The known types are the keys of `AuditEvents`, mapped or excluded: `AuditEventsTest` already fails for an event that is missing there, so the list cannot fall behind. The relay does not start if a subscription is for a type outside the list.

A type that a release removes or renames goes into a set of retired names next to it. Those events are marked as delivered, as today. Every cleanup logs a warning with the number of waiting events per unknown type.

This does not cover a new subscription to a type that the old release knows too: the old release would mark such an event as delivered. Only the rule that releases do not run side by side prevents that, and README says so.

*Alternative:* one delivery row per event and subscriber. It would cover that case, but multiplies the rows and makes the name of each subscriber permanent, for a situation that `upgrade.sh` excludes.

### 5. One replica publishes at a time

Migrations lock already, both those of Flyway and those of DBOS. `publishDefinitions` runs all its commands while a separate connection holds a session lock (`pg_advisory_lock`). The second replica then finds everything published and compares the content, as on any restart. A session lock and not a transaction, as `idle_in_transaction_session_timeout` ends those after a minute.

### 6. The executor ID comes from the container

The default becomes `${ASF_EXECUTOR_ID:${HOSTNAME:local}}`, and Compose no longer sets it. A container that restarts keeps its host name and recovers its workflows at once, as today. For one that is replaced, the sweep does it. Two processes with the same ID do no harm beyond repeated steps, for the reason in *Context*.

### 7. In Compose, HAProxy in front of several control planes

`ASF_CONTROL_PLANES` in `deploy/.env` (default 1) decides which file `compose.sh` adds, as `ASF_SANDBOX_PLATFORM` does for sandboxes:

- `compose.single.yaml`: the published ports, which move there from `compose.yaml`. Nothing else changes.
- `compose.replicas.yaml`: that number of control planes without published ports, and `control-plane-proxy`, which publishes both ports. The workers and both gateways get its address as `ASF_CONTROL_PLANE_URL`.

HAProxy finds the replicas through the DNS of Podman, checks the readiness of each on port 9080 and sends a request to another replica if the connection is refused. It repeats nothing that a replica may have received; the callers do that where it is safe (decision 9). It keeps the `Host` header, which previews need, and its timeout is longer than the longest read timeout of a caller. It joins `agents` and an egress network of its own for the published ports, has no secret and is pinned by digest. Like any proxy without TLS it sees tokens and passwords, so its log holds no headers.

On one host this covers a crash or a hang of a process, not the loss of the host. For several machines, README lists what operators have to provide: a load balancer with a readiness check, the same configuration and keys everywhere, synchronised clocks (some leases use the time of the process) and enough database connections.

Tried with podman-compose 1.5.0, Podman 5.7.0 and HAProxy 3.2 (task 1.2):

- The DNS of Podman gives the addresses of all replicas, and to the proxy only those of the network that they share. `server-template` with a resolver finds a new one within seconds, and one that was killed is left out by the first refused connection, so no request fails. With none left, the answer is 503 after about 3 seconds, and at once from then on.
- A frozen replica still accepts connections. Requests that reach it before its second failed check (about 6 seconds) hang until the caller gives up.
- The number is set with `scale:` in `compose.replicas.yaml`. podman-compose ignores `deploy.replicas` without `mode: replicated`. Its `--scale` takes one service, and sets **every other service** to one container. So workers are scaled with `up -d --no-deps --scale agent-worker=3 agent-worker`, which leaves the control planes alone.
- `depends_on` with a health check waits for all replicas. Podman then does not remove one replica while the containers that depend on it exist; `upgrade.sh` removes these first already, and killing one is not affected.

*Alternative:* several addresses in `ASF_CONTROL_PLANE_URL`. Each of the clients would need its own failover, and people with a browser would still have one address.

*Alternative:* a proxy in every deployment. One more process for all, for the benefit of few.

### 8. The upgrade stops all of them

`upgrade.sh` already acts on services and not on single containers. It gets the number of control planes from `deploy/.env`, waits until every one is ready, and leaves the proxy running, which answers 503 meanwhile. Its default wait for open workflows grows from 120 to 240 seconds, so that a workflow of a lost replica can be taken over first.

### 9. The gateways ask again

A worker already repeats its report and tolerates a failed renewal, and the LLM gateway repeats usage. The tool gateway does not repeat its questions: if the check of the run token or the admission of a call fails, the worker loses its tools and the run an attempt, even with another replica at hand.

So the tool gateway asks up to three times, with short pauses, when the connection fails or the answer is 502, 503 or 504. The check only reads. The admission is safe with the ID that the model gave the call: if the first request was admitted and only its answer was lost, the ledger does not admit it again but says that the outcome is unknown, which the agent is told. A call without an ID is not repeated. The budget check of the LLM gateway only reads and is repeated in the same way. So are the two other reads of the first tool call of a run, its starting change and the merge that it has to resolve.

A read timeout is not repeated: the caller has waited as long as it can, and three times 10 seconds would hold up a call for longer than its worker expects. The note that the sandbox of a run is open (`openWorkspace`) is not repeated either, as the second answer would say that it was open already, which means that another worker has the run. A replica that is lost in the few milliseconds of that request still costs the run an attempt.

*Alternative:* let HAProxy repeat requests. It cannot tell which ones are safe.

### 10. Tests

- **With PostgreSQL**, in `asf-control-plane-runtime`: takeover of a workflow with an unknown executor, a step that is still running while its workflow is taken over, the limit, and two contexts that start at once.
- **`ReplicationIT`** in `asf-e2e-tests`: two control planes behind a small TCP proxy of the test. One is killed for good while work items run, a review is written afterwards, and each work item is delivered once.
- **`UpgradeIT`**: the Compose files with two control planes.

## Risks / Trade-offs

- [A transition really takes more than two minutes, for example because the database is slow] → It is taken over and repeated safely, and given up after five times. The limit is a setting.
- [A work item stands still for up to about two and a quarter minutes after a loss] → Only if the lost replica was in the middle of a transition; events that were not delivered go on at once.
- [A request that a dying replica had received fails] → Those of decision 9 are repeated. A person in the browser tries again, and a claim whose answer was lost waits for its lease and costs that attempt, as today.
- [`SignInLimit` counts in memory, so each replica allows its own tries] → Two or three times as many wrong passwords per half minute. Accepted, and README says so.
- [`ASF_VERIFICATION_PARALLELISM` and `ASF_MERGE_PARALLELISM` count per replica] → README says so: more replicas can mean more sandboxes at once.
- [The proxy is one more thing that can fail] → It keeps no state and is restarted; only those who choose replicas have it.
- [A later version of DBOS changes how a resume or the owner token works] → The tests with PostgreSQL check the behaviour, not the calls.

## Migration Plan

1. Upgrade with `upgrade.sh` as usual. The migration adds the table `platform.lease`. `dbos.application.version` stays, as no step changes.
2. `ASF_EXECUTOR_ID` can go from `deploy/.env`. No workflow is open after an upgrade, so none depends on the old ID.
3. If wanted, change the number of control planes as README ("Scaling") says: stop the workers, `deploy/compose.sh down --remove-orphans`, set `ASF_CONTROL_PLANES=2`, `up -d`. Without `--remove-orphans`, workers that were scaled stay and keep Podman from removing the rest.

The protection of unknown events begins with this release: the release before it still marks them as delivered.

To go back, set `ASF_CONTROL_PLANES` to 1 in the same way and return to the old images. The old release ignores the table.
