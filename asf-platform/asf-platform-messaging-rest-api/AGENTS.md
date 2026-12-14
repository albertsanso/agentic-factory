# asf-platform-messaging-rest-api

HTTP side of event delivery, for operators.

## Contents

- `FailedEventController`: `GET /events/failed` and `POST /events/{eventId}/replay`

## Rules

- A module of its own, so that the `-persistence` modules, which use `asf-platform-messaging`, get no web stack.
- Calls `FailedEvents` directly: the platform is not a bounded context and has no `core`, so there are no commands or queries.
- An unknown event answers 404, one that is not set aside 409.

## Dependencies

- Uses: `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`).
