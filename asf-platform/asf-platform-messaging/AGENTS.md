# asf-platform-messaging

Transactional outbox and in-process event delivery.

## Contents

- `Outbox`: appends an event in the caller's transaction
- `OutboxRelay`: delivers due events of the types that this release knows to subscriptions, and records failures
- `EventTypes`: the known types of a release and those that it has retired
- `RetryPolicy`: the number of attempts and the wait before each retry
- `FailedEvents`: lists the events that were set aside, and replays one, naming who did it: `EventReplayed` is appended in the same transaction, and a replay that is refused records nothing
- `OutboxCleanup`: removes delivered events after the retention period, and warns about events of unknown types that wait
- `Lease`: lets one replica at a time do a piece of work, by the clock of the database (`platform.lease`)
- `StartLock`: lets replicas that start at the same moment do a part of their start one after the other (a lock of the session)
- `Subscription`: binds an event type to a handler
- `OutboxListener`: hears of each appended event after the commit
- `OutboxRecorder`: takes note of each event inside the transaction that appends it, with the event ID; a recorder that throws fails the append and rolls the transaction back

## Rules

- `OutboxListener`s hear of an event once, after its transaction commits and never on a rollback; one that throws is logged. They are for telemetry, not for work that must happen: use a `Subscription` for that.
- `OutboxRecorder`s run in the transaction, after the insert; use one only for what must exist or not exist together with the event (the audit journal). They must not call anything that appends an event.
- `Outbox.append` fails outside a transaction (`Propagation.MANDATORY`).
- Events are stored and matched by simple class name: keep names unique. To remove or rename an event, add its old name to the retired types (`AuditEvents.RETIRED` in `asf-control-plane-runtime`): pending events of that name then count as delivered. Without that they wait for ever.
- An event of a type that is neither known nor retired is left alone, for a process of the release that recorded it. It uses up no attempt and no place in a batch. A subscription to a type that is not known stops the start. This does not protect a new subscription to a type that an older release knows too: that release would mark the event as delivered, so two releases must not run side by side.
- Each event is delivered in its own transaction. If a handler throws, all its handlers run again at the next attempt, so they must be idempotent.
- A failure, also an `Error` or an unreadable payload, is recorded in a second transaction: the event is retried after a growing delay, and set aside (`failed_at`) after the last attempt. An event is pending without `published_at` and `failed_at`.
- The state of a delivery is in the outbox row and all times are those of the database, so replicas need no coordination.
- A sweep needs no `Lease` if replicas cannot get in each other's way: its rows are claimed or locked (`skip locked`), read again under a lock before a change, or changed with the same result by both. Use a lease only where that is not enough: work that costs something outside the database for each replica (requests to GitHub), or that counts how often it was done (takeovers of workflows).
- A lease only saves work. A process that was paused may act after its lease went to another one, so what is done under it must be safe to do twice. Hold it again before each longer part of the work, and stop when that fails.
- Only delivered events are removed. Events without a subscription count as delivered.
- The classes are not Spring components: the runtime wires and schedules them.
- Owns the `platform` schema (`src/main/resources/db/migration/platform`).

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-persistence`, `asf-governance-persistence`, `asf-platform-messaging-rest-api`, `asf-work-management-persistence`

## Tests

`./mvnw test -pl asf-platform/asf-platform-messaging -am`, with PostgreSQL in Testcontainers. Also covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
