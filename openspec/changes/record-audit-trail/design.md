# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

```
 commit --> work item --> intent (requester)
 (change_set)  |
               +--> runs --> agent version --> prompt, model
               |      +--> model calls --> content, deleted after 90 days
               |      +--> tool calls (hashes), reports, change sets
               +--> risk, gate decisions (a trigger refuses changes)
```

- These records exist, each in the schema of its context. No endpoint joins them, and tool calls can only be read with SQL.
- Aggregates record events, and the `-persistence` adapters append them to the outbox in the transaction of the state change. `Outbox.append` refuses to run without one.
- Published events are thin. `IntentReceived` holds an ID, `ToolInvoked` has no work item, and none names the person, except `GateDecided`.
- A `Subscription` gets the event and its ID, not the time when it happened. All handlers of an event share one transaction, so one that fails holds back the workflow as well, and after 20 attempts the event is set aside.
- `pause` and a change of a budget record no event.
- `model_call_content.sha256` is in the row that the retention deletes, and no event carries it.
- The control plane uses one database user, also for migrations.

## Goals / Non-Goals

**Goals:**

- No context needs to know that there is an audit.
- What happened and its entry cannot disagree.
- The journal stays small and free of content.

**Non-Goals:**

- Evidence against an administrator of the database or a compromised control plane. The owner of a table can drop its trigger.
- Rebuilding state from the journal (event sourcing).
- Protecting the tables that provenance reads besides the journal. Nothing deletes from them, but runs, work items and tool calls are rows that change.

## Decisions

### Provenance is a query, not a copy

Governance composes the answer from the contexts that own the facts, and from the journal for what nobody else keeps. A copy of everything would hold each fact twice, with the question which one is right, and would be empty for all earlier work.

*Alternative:* a complete event log as the only source. It needs events that carry far more than today, and the content of those is what the journal must not hold.

### The journal is written where events are appended

`Outbox` gets a second kind of observer, `OutboxRecorder`, which `append` calls in the transaction, after the insert, with the ID of the event. Unlike an `OutboxListener`, which hears of events after the commit and whose failure is only logged, a recorder that fails rolls everything back.

```
 command --> aggregate --> repository (transaction)
                             |-- state
                             |-- Outbox.append --> platform.outbox
                             |        '--> OutboxRecorder --> governance.audit_entry
                             commit: all or nothing
```

The control plane implements it as `AuditRecorder`, next to its subscriptions: it maps the event to an entry and pushes `RecordAuditEntryCommand`. It throws if the response is not a success, as a bus may report a failure instead of throwing. The bus is injected lazily, because its handlers need repositories that need the outbox.

So everything to be recorded is an event, and the contexts keep doing what they do. The outbox may still remove its events after the retention.

*Alternative:* a `Subscription`, as first proposed. The entry would come later and without the time, a failure would stop work instead of one action, and an event that was set aside would have no entry until somebody replays it.

*Alternative:* an `AuditLog` interface that each handler calls. Every context would depend on governance, and a forgotten call would go unnoticed.

### Which events become entries is a list, checked by a test

| Event | Change | Entry holds, besides work item and run |
| --- | --- | --- |
| `IntentReceived` | gets `requester` | actor |
| `WorkItemActionTaken` | new: work item, action, actor | actor, action (`ANSWER`, `RETRY`, `CANCEL`, `PAUSE`, `RESUME`) |
| `BudgetChanged` | new: work item, both amounts, actor | actor, amounts |
| `GateDecided` | | actor, gate, approved |
| `EventReplayed` | new: event ID, its type, actor | actor, event ID and type |
| `TranscriptRead` | new: run, work item, actor | actor |
| `PullRequestMerged` | gets `mergedBy` | actor, merge commit |
| `RunStarted` | gets `agentRole`, `agentVersion` | stage, attempt, role, version |
| `ModelUsageRecorded` | gets `contentSha256` | call ID, hash |
| `StageRequested`, `RunCompleted`, `DefectsFound`, `RunFailed`, `GateRequested`, `BudgetExceeded`, `ArtifactStored`, `DeliveryRequested`, `PullRequestOpened`, `PullRequestFeedback`, `PullRequestClosed`, `DeliveryFailed`, `ReworkRoundStarted`, `WorkItemBlocked`, `WorkItemCancelled`, `WorkItemDone` | | IDs, stage, attempts, kinds and numbers |
| `ToolInvoked` | | no entry: up to two events for each of up to 500 calls per attempt, and `tool_call` keeps the same facts |

The mapping names each field that it takes. It never stores the payload, because findings, comments, feedback and reasons are content. A test lists all classes that implement `DomainEvent` and fails for one that is neither mapped nor excluded, so a new event needs a decision.

New fields are null in events from before the upgrade. `contentSha256` is null if the content was omitted: the hash of nothing would look like evidence.

`GateDecided` is recorded once, when the gate closes. If a gate needs several roles, provenance takes each decision from `gate_decision`, which a trigger protects already.

### The acting person travels in the command

The controllers pass the name of the authenticated caller to the commands `answer`, `retry`, `cancel`, `pause`, `resume`, `SetBudget` and the replay, as they do for intents and gates. `WorkItem` records `WorkItemActionTakenEvent` in these methods, after the check that the action is allowed, and not when cancelling again changes nothing. The transitions that the system makes itself do not record it: closing the pull request ends the work through `closed`, which must not use the method of the person.

The replay runs in a transaction that also appends `EventReplayed`. The work item comes from the payload of the replayed event if it has one.

### Reading a transcript is recorded before it is returned

`TranscriptController` runs the query, pushes `RecordTranscriptReadCommand`, and returns the content only if that succeeded. A request for an unknown run, or a refused one, is not recorded.

### Who merged comes from the platform

The pull request that the check reads already names the account in `merged_by`. `PullRequestState` and `PullRequestMerged` get it, and the journal keeps it; `change_set` does not need it. It is a GitHub login, not a name of the users file, and the entry says so in `actor_source`. GitHub does not name who closed a pull request in the same answer, so that stays unknown, and provenance does not claim a missing link for it.

### The table

```sql
create table audit_entry (
    seq          bigint generated always as identity primary key,
    event_id     uuid        not null unique,
    recorded_at  timestamptz not null,
    type         text        not null,
    work_item_id uuid,
    run_id       uuid,
    actor        text,
    actor_source text,       -- API or GITHUB
    detail       text        not null   -- the named fields, as JSON
);
```

It comes with indexes on the work item, and on the run for the transcripts that were read. Triggers refuse `update`, `delete` and `truncate`, as for `gate_decision`. `seq` gives the order of writing; transactions that run at the same time can commit in another one, so a gap in `seq` proves nothing.

`AuditEntry` is an entity of governance with a repository that can only append and read. The journal has no retention. Entries hold names of people, so if a privacy rule sets a limit, a later change adds one, and with it an exception in the trigger.

### Three endpoints

- `GET /work-items/{id}/provenance`
- `GET /commits/{sha}/provenance`, with the full SHA. `ChangeDeliveryApi` gets `findByCommit`, which looks in `change_set.merge_commit` and `change_set_factory_commit`, both with a new index.
- `GET /audit-entries?workItemId=&after=&limit=` for the journal itself: reads of transcripts and replays are not provenance, and a replay may belong to no work item. It returns at most 500 entries, oldest first, and `after` is the last `seq` seen.

Limits of the lookup, to be stated in the README: after a rebase merge GitHub creates new commits and reports only the last, so the others are not found, but their message names the work item in `ASF-Work-Item`. Commits that people pushed to the branch are not found either.

`FindProvenanceQuery` in `asf-governance-core` uses `WorkItemApi`, `ChangeDeliveryApi`, the assessments, gates and journal of governance, and a new interface `RunHistory` in `asf-agent-execution-api`: the runs of a work item with role, agent version, model, attempts and status, their model calls with whether the content is still there, their tool calls without content, and the artifacts they produced. It is served in process like `StageResults`, and only governance uses it.

### What counts as missing

A fixed set, each with a reason:

| Missing | When |
| --- | --- |
| `JOURNAL` | The work item has no `IntentReceived` entry: it started before the upgrade. Says that actions and hashes from before are unknown. Replaces the others that follow from it |
| `MODEL_CALLS` | A run succeeded or found defects and has no model call |
| `CONTENT_HASH` | A model call has no hash: its content was omitted, or an old worker did not name the attempt |
| `ARTIFACT` | A run succeeded or found defects and has no report |
| `MERGED_BY` | Merged, and the platform named nobody |

Content that was deleted after its retention is not missing: the call says `contentDeleted`. A change that needed no approval says so.

## Risks / Trade-offs

- [A failure of the journal stops all state changes, not only those of people] → It is one insert into the same database, which would fail as well if the database is down. The mapping takes fixed fields only, so no content can make an insert fail.
- [A usage report that can never be stored stops all reports that follow it in the LLM gateway] → The entry of `ModelUsageRecorded` holds an ID and a hash of fixed length, and a test covers a report without content.
- [The journal grows with each model call] → One short row per call, next to the rows that `model_call` and `model_usage` keep for good already.
- [Provenance of a long work item is large] → Tool calls are the bulk, at some hundred bytes each and at most 500 per attempt. Paging can come with the screen of `trace-agent-runs`.
- [The gateway loses calls that it had not reported when it is killed] → The journal cannot know of them. The README says so.
- [The hash proves the stored bytes, not the JSON of the API, which is rendered anew] → The README says how to get the bytes: from `model_call_content.content` while they exist. An export belongs to `trace-agent-runs`.

## Migration Plan

Only the control plane is replaced. Flyway adds `governance.audit_entry` and the indexes in `change_delivery`. Events that wait in the outbox are read with null in their new fields. Steps of workflows do not change, so `dbos.application.version` stays.

Earlier work gets no entries: who acted is not known, and an invented entry would be worse than a missing one.

To roll back, return the control plane to its release. It ignores the new events, the new fields and the table. What happens while it runs has no entries, and the journal does not show that gap for work that started before, so note the time of a rollback.

## Open Questions

None.
