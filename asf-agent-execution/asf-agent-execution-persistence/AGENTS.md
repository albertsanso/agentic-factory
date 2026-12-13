# asf-agent-execution-persistence

JPA implementation of `RunRepository`; the run queue is a table.

## Contents

- Package `run`: all of the classes below
- `RunRepositoryJpa`: implements the port; translates recorded events to the records in `api` and appends them to the outbox
- `RunJPA`, `RunJPAToRunMapper`, `RunToRunJPAMapper`: the row and its mapping
- `RunRepositoryHelper`: Spring Data and native queries, used only here

## Rules

- Owns the `agent_execution` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Claiming uses `for update skip locked`. Cancelling waits for the locks instead, so that it misses no run. Every other update locks the row before it loads the run, because `Run` decides on what it loaded.
- `requested_at` orders the queue; the database sets it and the domain does not know it.
- Events are appended in the same transaction as the state change. An event the translation does not know fails the write.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-agent-execution-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
