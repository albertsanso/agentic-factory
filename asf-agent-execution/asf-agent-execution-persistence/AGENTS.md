# asf-agent-execution-persistence

JPA implementation of `RunRepository`, `ModelCallRepository`, `ToolCallRepository`, `EgressRequestRepository`, `AgentVersionRepository`, `PublishedVersions`, `AgentPinRepository`, `AgentCanaries` and `ReleasedVersions`; the run queue is a table.

## Contents

- Package `agentversion`: `AgentVersionRepositoryJpa`, `AgentVersionJPA`, mappers and helper; versions are only inserted; tools, limit and rules are one JSON column (`AgentSettings`), `changes` (V14) and `context_tokens` (V15) columns of their own. `PublishedVersionsJdbc` (plain JDBC) reads the same rows with where they came from (V23: base, publisher, reason, approval and who decided), and stores versions that people publish: it adds nothing if the number is taken, decides only one that waits, and appends the events
- Package `externaltool`: `ExternalToolsJdbc` (plain JDBC) on `external_tool`, `external_tool_definition` (insert-only, by digest) and `tool_server` (V27); an advisory lock serialises changes of one tool, and events are appended with the change
- Package `agentpin`: `AgentPinRepositoryJpa`, `AgentPinJPA`, mapper and helper; a pin is inserted only if there is none, in the transaction of the caller's action
- Package `agentrelease`: `ReleasedVersionsJdbc` (plain JDBC) on table `agent_release` (V17); it appends `AgentVersionReleased` to the outbox in the same transaction, and inserts nothing if the sequence is taken; the release of the version of a canary ends that in the same transaction, or rolls both back
- Package `agentcanary`: `AgentCanariesJdbc` (plain JDBC) on table `agent_canary` (V22), where a partial unique index allows one running canary per role; it computes the figures in one query, shares its rule of counted runs (`COUNTS`) with the cost of a version and the work behind a comparison, notes `ready_at` (V24) and appends `AgentCanaryStarted` and `AgentCanaryEnded`. V22 also adds `agent_pin.canary`, `agent_pin.rounds_used_at` and `run.question`
- Package `run`: all of the classes below
- `RunRepositoryJpa`: implements the port; translates recorded events to the records in `api` and appends them to the outbox, except `AttemptEndedEvent`, which it stores as a row of `sandbox_removal` in the same transaction and which never reaches the outbox
- `RunRepositoryJpa` implements `Replays` too: a partial unique index (V26) allows one unfinished replay per run, and `run` holds `replay_of`, `requested_by` and `start_three_way`
- `RunJPA`, `RunJPAToRunMapper`, `RunToRunJPAMapper`: the row and its mapping (`failure_cause` V18, `trial` V19, `ended_at` V24, null for runs that ended before); `purpose` (V21) tells a proposal from work
- `RunRepositoryHelper`: Spring Data and native queries, used only here
- Package `modelcall` (also `model_redaction`, keyed by run, place and kind, so that a conversation sent again leaves one row): `ModelCallRepositoryJpa`, `ModelCallJPA`, `ModelUsageJPA` and their helper; the repository inserts a call only if its ID is new, reads the usage of a work item in one query, and adds up the cost of a run or work item in SQL
- `model_call_content` (V11) holds the content with a hash, work item and attempt, and `ended_work_item` when work items ended; `TranscriptRepositoryJdbc` (plain JDBC, in package `modelcall`) reads, marks and deletes them
- Package `runtrace`: `RunTraceReaderJdbc` (one query per source of a trace, never content) and `RunListingJdbc` (one query per page; cost and duration are added up for the runs of the page)
- `run_attempt` (V25: run, attempt, claim and end) is written by `RunRepositoryJpa` from `RunStartedEvent` and `AttemptEndedEvent`, in the transaction of the run; `model_call.attempt` and `.shortened` (V25) by `ModelCallRepositoryJpa`
- Package `contextpack`: `ContextPackRepositoryJdbc` (plain JDBC) on table `context_pack` (V16: one row per run and attempt, the parts as JSON); the first insert wins
- Package `taskmerge`: `TaskMergeRepositoryJdbc` (plain JDBC) on table `task_merge` (V20: status, attempt, `due_at`, the other side of a conflict and its files); it takes the next due row with `for update skip locked`, appends the published events, and stores an ended attempt as a pending removal. V20 also adds the task and the pinned start to `run`
- Package `sandboxremoval`: `SandboxRemovalRepositoryJdbc` (plain JDBC) implements `SandboxRemovalRepository` on table `sandbox_removal` (V12: run, attempt, recorded, due); `record` inserts a row due after 30 seconds, `takeDue` moves one due row 30 seconds ahead with `for update skip locked` in one statement, and `removed` deletes the row two minutes or more after it was recorded and otherwise makes it due then
- Package `egressrequest`: `EgressRequestRepositoryJpa`, `EgressRequestJPA` and their helper; table `egress_request` (V13) has no foreign keys and is unique on run, attempt and sequence; the insert ignores a repeat, except that a request first stored without a tool call gets the tool call of a later one
- Package `toolcall`: `ToolCallRepositoryJpa`, `ToolCallJPA` and their helper; the results of calls are in a table of their own, without an entity

## Rules

- Owns the `agent_execution` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `V9__agent_registry.sql` pinned every work item that had runs to `1.0.0` of each role it ran, and gave those runs that version.
- Claiming uses `for update skip locked`. Cancelling waits for the locks instead, so that it misses no run. Every other update locks the row before it loads the run, because `Run` decides on what it loaded.
- `requested_at` orders the queue; the database sets it and the domain does not know it. `run.output` is still written but no longer read; the table `imported_change` (V6) and `run.base_commit` and `run.patch` are neither written nor read by the code, only by the backfill of `knowledge`, so they stay and stay `text`: the artifacts are the source (`asf-knowledge`).
- The settings of an agent version hold `produces`; a version stored without it produces the default type.
- `model_call_content.content` is `bytea`, because PostgreSQL stores neither `text` nor `jsonb` with a null character. It has no foreign key either; `ended_work_item` outlives the content so that late content is deleted by the next pass.
- `model_call` has no foreign key to `run`, so that an insert does not wait for the lock on the run.
- `tool_call` holds no content of arguments or results. `tool_call_result` holds results, as bytes, only while their attempt runs.
- `inAttempt` takes a transaction-scoped advisory lock on the run and attempt, so that counting and looking up a key cannot race. `tool_call` has no foreign key to `run`, for the same reason as `model_call`.
- Events are appended in the same transaction as the state change. An event the translation does not know fails the write.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-agent-execution-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `PublishedVersionPersistenceTest`, `AgentFiguresPersistenceTest`, `CanaryPersistenceTest`, `SandboxRemovalRepositoryTest`, `RunTracePersistenceTest`, `RunTraceMigrationTest`, `AgentPinMigrationTest`, `AgentPublicationTest` and `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
