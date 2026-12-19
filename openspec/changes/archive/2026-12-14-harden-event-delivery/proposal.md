# Proposal

## Why

The outbox relay always reads the 100 oldest pending events. Events that fail every time are retried for ever, and once 100 of them exist no newer event is delivered and the whole factory stops. Delivered events are never removed, so the table only grows.

## What Changes

- Retry failing events with increasing delays, and set them aside after a limit (20 attempts, about an hour).
- Let an operator list the events that were set aside, with their error, and replay them one by one over HTTP.
- Remove delivered events after a retention period, 30 days by default, counted from their delivery.

## Capabilities

### New Capabilities

- `event-delivery`: retries, dead letters and retention of domain events

### Modified Capabilities

None.

## Impact

- **Affected:** `OutboxRelay`, `platform.outbox` schema, configuration of the control plane; new module `asf-platform-messaging-rest-api`.
- **API:** new `GET /events/failed` and `POST /events/{eventId}/replay`. Nothing existing changes.
- **Data:** the first cleanup after the upgrade deletes events that were delivered longer ago than the retention period.
- **Roadmap phase:** 1
- **Depends on:** nothing
