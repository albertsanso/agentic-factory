# asf-platform-messaging

Transactional outbox and in-process event delivery.

## Contents

- `Outbox`: appends an event in the caller's transaction
- `OutboxRelay`: delivers pending events to subscriptions
- `Subscription`: binds an event type to a handler

## Rules

- `Outbox.append` fails outside a transaction (`Propagation.MANDATORY`).
- Events are stored and matched by simple class name: keep names unique and do not rename them while events are pending.
- Each event is delivered in its own transaction. If a handler throws, the event stays pending and all its handlers run again, so they must be idempotent.
- Owns the `platform` schema (`src/main/resources/db/migration/platform`).

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-execution-persistence`, `asf-work-management-persistence`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
