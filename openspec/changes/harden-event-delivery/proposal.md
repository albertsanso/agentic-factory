# Proposal

## Why

The outbox relay always reads the 100 oldest pending events. Events that fail every time are retried for ever, and once 100 of them exist no newer event is delivered and the whole factory stops. Delivered events are never removed, so the table only grows.

## What Changes

- Retry failing events with increasing delays and set them aside after a limit.
- Let an operator see and replay events that were set aside.
- Remove delivered events after a retention period.

## Capabilities

### New Capabilities

- `event-delivery`: retries, dead letters and retention of domain events

### Modified Capabilities

None.

## Impact

- **Affected:** `OutboxRelay`, `platform.outbox` schema.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Is retention allowed to delete events before the audit trail (`record-audit-trail`) has its own copy?
