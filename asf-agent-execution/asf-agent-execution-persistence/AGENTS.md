# asf-agent-execution-persistence

JPA implementation of `RunRepository`, `ModelCallRepository` and `ToolCallRepository`; the run queue is a table.

## Contents

- Package `run`: all of the classes below
- `RunRepositoryJpa`: implements the port; translates recorded events to the records in `api` and appends them to the outbox
- `RunJPA`, `RunJPAToRunMapper`, `RunToRunJPAMapper`: the row and its mapping
- `RunRepositoryHelper`: Spring Data and native queries, used only here
- Package `modelcall`: `ModelCallRepositoryJpa`, `ModelCallJPA`, `ModelUsageJPA` and their helper; the repository inserts a call only if its ID is new, reads the usage of a work item in one query, and adds up the cost of a run or work item in SQL
- Package `toolcall`: `ToolCallRepositoryJpa`, `ToolCallJPA` and their helper; the results of calls are in a table of their own, without an entity

## Rules

- Owns the `agent_execution` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Claiming uses `for update skip locked`. Cancelling waits for the locks instead, so that it misses no run. Every other update locks the row before it loads the run, because `Run` decides on what it loaded.
- `requested_at` orders the queue; the database sets it and the domain does not know it. `imported_change` (V6) holds what a branch held when feedback sent the work back; its `imported_at` is ordered against `requested_at` of the finished runs, in one native query.
- `model_call` has no foreign key to `run`, so that an insert does not wait for the lock on the run.
- `tool_call` holds no content of arguments or results. `tool_call_result` holds results, as bytes, only while their attempt runs.
- `inAttempt` takes a transaction-scoped advisory lock on the run and attempt, so that counting and looking up a key cannot race. `tool_call` has no foreign key to `run`, for the same reason as `model_call`.
- Events are appended in the same transaction as the state change. An event the translation does not know fails the write.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-agent-execution-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
