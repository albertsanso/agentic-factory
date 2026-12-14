# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- `OutboxRelay` polls every 500 ms, selects up to 100 pending IDs by age, and delivers each event in its own transaction. A failure rolls that transaction back, so nothing about the failure is stored.
- It catches only `RuntimeException`. An `Error` from a handler ends the whole batch, so a single event can hold up every event after it.
- All handlers call `WorkflowStarter`, which only starts a DBOS workflow whose ID is the event ID. Handlers are fast and idempotent, and transitions ignore the outcome of a run that the work item no longer waits for. A late replay is therefore safe.
- `platform.outbox` is the only copy of an event. Only the relay and tests read the table.
- Replicas of the control plane may run the relay at the same time; `for update skip locked` keeps them apart.

## Goals / Non-Goals

**Goals:**

- A short outage fixes itself, without an operator.
- All state of a delivery is in the outbox row, so restarts and replicas need no coordination.

**Non-Goals:**

- Failures inside a started workflow. Once a workflow has started, its event is delivered; DBOS repeats the steps, and replaying the event would start nothing, as the workflow ID exists already.
- Events without a subscription. They still count as delivered, because `BudgetExceeded` has none on purpose. So a renamed event record is still marked as delivered without effect.
- Editing, discarding or bulk-replaying failed events, and alerts (`add-observability`).
- Recording who replayed an event. There is no identity before `authenticate-services`.

## Decisions

### The state of a delivery is columns of the outbox

`V2` of the `platform` schema adds to `outbox`:

| Column | Meaning |
| --- | --- |
| `attempts int not null default 0` | Failed attempts since it was recorded or last replayed |
| `next_attempt_at timestamptz not null default now()` | Not delivered before this time |
| `failed_at timestamptz` | Set when the event is set aside |
| `last_error text` | Error of the latest failure |

An event is pending without `published_at` and `failed_at`. The index `outbox_pending` is replaced by one on `(next_attempt_at, id)` for pending events, and a partial index on `published_at` serves the cleanup.

Alternative: **a separate dead-letter table.** Moving rows back and forth gains nothing here: failed events are few, and the partial index already keeps them out of the relay's way.

### The relay reads what is due, longest due first

The batch is the pending events with `next_attempt_at <= now()`, ordered by `next_attempt_at, id`. A failed event moves behind the events that are due now, so a new event waits at most for those that were due before it, however many older ones fail. `deliver` repeats the whole condition under the row lock, because another replica may have delivered, delayed or set aside the event since the batch was read.

All times come from the database clock, so replicas need not agree on theirs.

Alternative: **keep the order by ID and read larger batches.** It only moves the limit.

### A failure is recorded in a second transaction

After the delivery transaction has rolled back, the relay updates the row in a new one: it raises `attempts`, stores the error and sets either `next_attempt_at` or `failed_at`. The update applies only if the event is still pending and `attempts` has the value that was read with the event, so two replicas cannot count one failure twice or overwrite a delivery.

- Any `Throwable` of a delivery counts, including unreadable payloads and `Error`s. The batch goes on with the next event.
- If the database is down, recording fails as well. The relay logs it, and no attempt is used up, so a database outage never sets events aside.
- The stored error is the class and message of the exception and its causes, cut to 2,000 characters. The stack trace goes to the log: `WARN` for a retry, `ERROR` with the event ID when the event is set aside.

Alternative: **count the attempt before the delivery.** It would also count attempts that kill the process, but costs a write for every event, and the handlers only start workflows.

### 20 attempts, from 1 second to 5 minutes

The wait after the nth failure is `min(1 s * 2^(n-1), 5 min)`. With 20 attempts an event is set aside after about an hour (3,511 seconds of waiting). Setting events aside stops work items until somebody acts, so the limit is generous; a failing event costs little with these waits. `asf.outbox.max-attempts`, `retry-delay` and `max-retry-delay` are in `application.yaml`, like `run-max-attempts`. The calculation is a plain class with a unit test.

There is no random spread: the relay delivers one event after the other anyway.

### Operators use HTTP, in a module of its own

| Request | Answer |
| --- | --- |
| `GET /events/failed` | 200 with up to 100 events, the longest set aside first: `eventId`, `type`, `payload`, `occurredAt`, `failedAt`, `attempts`, `error` |
| `POST /events/{eventId}/replay` | 202; 404 for an unknown event, 409 for one that is not set aside |

A replay is one conditional update: `attempts` to 0, `failed_at` to null and `next_attempt_at` to now. `last_error` stays until the next failure replaces it. The relay then delivers the event as usual, so the second of two people gets 409, or both see the event fail again. An event that the cleanup has removed is unknown.

`FailedEvents` in `asf-platform-messaging` has the two operations. The controller is in the new module `asf-platform-messaging-rest-api`, because the `-persistence` modules use `asf-platform-messaging` and must not get a web stack. It calls `FailedEvents` directly: the platform is not a bounded context and has no `core`, so the rule about the buses does not apply.

Like the rest of the API, the endpoints have no authentication and are reachable only from this machine by default. The payload can contain text of agents, which `GET /work-items/{id}` shows already.

Alternative: **document SQL statements.** Simple, but every operator would need write access to the database, and a wrong `where` re-delivers or loses events.

### Cleanup every hour, 30 days after delivery

`OutboxCleanup` deletes events with `published_at` before now minus `ASF_OUTBOX_RETENTION` (default `30d`), 1,000 per transaction until none is left, so that no long transaction blocks the relay. It starts on its own schedule, `asf.outbox.cleanup-interval` of one hour. Replicas may run it at the same time: the rows are selected with `for update skip locked`. A retention, delay, interval or attempt limit that is not above zero stops the process at startup, like a wrong budget.

### Retention does not wait for the audit trail

The audit trail (`record-audit-trail`) will get its own copy through a `Subscription`. An event counts as delivered only when all its handlers succeeded, and only delivered events are removed, so from then on no event can disappear before it is copied. Until then events older than the retention period are lost to a later audit trail; runs, work items and costs stay in their own tables. Whoever wants to keep the events sets a longer retention.

Alternative: **no cleanup until the audit trail exists.** It depends on three changes that are not planned in detail, and the table would grow until then.

## Risks / Trade-offs

- [An outage longer than an hour sets many events aside, and each must be replayed by hand] → Most outages are of the database, which use up no attempts. The README shows a loop over the list.
- [A work item whose event was set aside looks `IN_PROGRESS` or `RECEIVED` and does not move] → The log has an `ERROR`, and the payload in the list names the work item.
- [A recovered handler waits up to 5 minutes for the next retry] → Accepted.
- [The first cleanup deletes the old history] → The README says so under "Upgrade", with the setting that prevents it.

## Migration Plan

- `V2` adds columns with constant or `now()` defaults and replaces an index. Pending events are due at once, in the order of their IDs.
- `dbos.application.version` stays the same, as no workflow step changes. No workflow has to finish first.
- Set `ASF_OUTBOX_RETENTION` before the first start to keep events longer than 30 days.
- Going back needs no change of the database: the old release ignores the new columns. It retries events that were set aside, for ever, as before. Deleted events do not come back.
