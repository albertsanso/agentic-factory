# asf-agent-execution-persistence

JDBC implementation of `RunRepository`; the run queue is a table.

## Contents

- `JdbcRunRepository`

## Rules

- Owns the `agent_execution` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Claiming uses `for update skip locked`. Updates by a claim are guarded by `attempt` and status `RUNNING`: keep that guard.
- Events are appended in the same transaction as the state change.

## Dependencies

- Uses: `asf-agent-execution-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
