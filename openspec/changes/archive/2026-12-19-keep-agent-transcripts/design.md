# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

```
 worker                  LLM gateway                      control plane
 holds the conversation  keeps no conversation            agent_execution.model_call
 knows the attempt  -->  CompletionRequest{runId}   -->   PUT /runs/{id}/model-calls/{callId}
                         UsageRecorder: queue in memory   usage and redactions, no content
```

- The gateway gets the whole conversation with every call and knows only the run, not the attempt. Reports arrive late, also after the run has started another attempt, so the control plane cannot work out the attempt either.
- `UsageRecorder` delivers one report at a time, for all runs, and repeats a failing one until the ledger takes it. A report that can never be stored would stop all that follow.
- Earlier answers of the model are sent back unread, in the format of the provider. Redaction does not touch them, and `redact-model-traffic` left secrets in answers to this change.
- Claude returns thinking blocks with an empty text unless the request asks for a summary.
- API users have exactly one role, `requester` or `operator`, and both read all work.

## Goals / Non-Goals

**Goals:**

- A transcript can be read without knowing the format of a provider.
- Recording never delays an agent and never endangers metering.

**Non-Goals:**

- A guarantee that no call is lost. A gateway that is killed loses the calls that it has not reported, as it loses their usage today.
- A page that shows transcripts: `trace-agent-runs`.
- A record of who read which transcript: `record-audit-trail`.

## Decisions

### Content is stored next to the model call, not as an artifact

A table `agent_execution.model_call_content` with the ID of the call as its key is written in the transaction that writes `model_call`.

```
 model_call (id, run_id, answered_at)                          stays
     ^
     | call_id
 model_call_content (call_id, run_id, work_item_id, attempt,   deleted after the retention
                     first_turn, sha256, content bytea,
                     omitted)
 ended_work_item (work_item_id, ended_at)
```

The report, its ID, its retries and the lookup of the run exist already, so a repeated report is ignored for free, and one `delete` by work item ends the life of the content. `sha256` lets `record-audit-trail` link to an entry and prove its content after it is gone.

`content` is JSON as bytes: PostgreSQL stores neither `text` nor `jsonb` with a null character, which tool results can hold.

*Alternative:* one artifact per call, as first proposed. The artifact store is for outputs of stages. Each call would add a version and an event that nobody reads. Its content is shared by hash between work items, so deleting needs a count of references and protection against a write at the same time, and its specification promises that earlier versions stay available. If the size becomes a problem, the content can move to object storage behind the repository.

### The worker names the attempt

`CompletionRequest` gets the attempt, which the worker knows from its claim, and the gateway passes it on. A request without one, from an older worker, is answered as before, and its usage is reported without content.

### An entry holds the turns after the last answer

`ModelCallUsage` gets an optional `content`:

| Field | Content |
| --- | --- |
| `attempt` | from the request |
| `firstTurn` | index in the conversation of the first turn that the entry holds |
| `system` | the system prompt, only if no answer precedes the new turns |
| `turns` | user messages and tool results, redacted |
| `answer` | model, outcome, summary of the reasoning, text and tool calls; null if the answer broke off |
| `omitted` | the reason why the other fields are empty, or null |

The new turns are those after the last assistant turn, as for redactions. The gateway needs no memory for that. After a cut-off answer, the next entry repeats turns, and `firstTurn` shows the overlap. An entry is ordered by `firstTurn`, then by the time of its answer. Offered tools and output schemas are left out: they follow from the agent version and the release.

*Alternative:* the worker reports the conversation. It sees the original text, so secrets would have to be found a second time, and an agent that dies would take its last turns with it.

### The answer is recorded in a neutral form

`ModelAnswer` gets the summary of the reasoning. The transcript holds it with `text` and `toolCalls` as the provider gave them, before the real values are restored, not `turn`, which is full of signatures and known only to the adapter.

The adapter asks for adaptive thinking with `display: "summarized"`. Adaptive thinking is what the configured models do anyway, and the display changes neither the thinking nor its price. The first text arrives earlier, as the summary is streamed.

### Secrets in answers are replaced in the copy

`Redactor` applies the values it knows from the conversation and its rules to the reasoning, the text and every string in the arguments, at any depth. What the rules find only here becomes `[redacted:<kind>:answer]`, without a number: numbers count the values of the conversation, and a later call could give the same number to another value.

The worker gets the answer as before. These replacements are not reported as redactions, because the provider had the values.

If this fails, the entry is reported as omitted, with the class of the exception only. Unlike a failure before the call, it does not fail the run: nothing has left the factory.

*Alternative:* store answers as received. A key that a model invents or derives would then be kept for months.

### Content travels with the usage but cannot hold it up

The gateway decides before it queues a report whether the content can be taken: above 5 MB, counted as UTF-8, it is replaced by `omitted`. The control plane does not validate the content and stores it as bytes, so there is nothing about it that could be refused for ever. Failures of the database hit usage and content alike and are retried as today.

The queue stays in memory. While the control plane is down, agents cannot use tools, which limits what can pile up.

*Alternative:* a queue and an endpoint of their own separate the two completely, but a call and its content could then be stored without each other, and a repeated report needs a second check.

### Operators and auditors read; the role is new

`GET /runs/{runId}/transcript` returns the attempts of a run with their entries. `SecurityConfiguration` allows it to `operator` and to the new role `auditor`. Run IDs are in `GET /work-items/{id}/usage`.

An auditor may call every `GET` that a requester may, and nothing else. As `approves` would give an auditor a say in gates, the users file refuses it for them, and the gate endpoints stay closed to the role.

*Alternative:* all users, who can read every change already. A transcript shows more: files that were only read, and the output of commands.

### The end of a work item starts the clock

Subscriptions to `WorkItemDone` and `WorkItemCancelled` write `ended_work_item`; the first time stays when an event is repeated. A scheduled command deletes the content of work items whose end is longer ago than `ASF_TRANSCRIPT_RETENTION` (`90d`), in batches. Reading leaves expired content out, so it does not matter when the deletion runs. The row in `ended_work_item` stays, so content that arrives late is deleted by the next pass.

The time is when the event is handled, not when the work item ended. The difference is seconds, and after an outage the content lives a little longer, never shorter.

Blocked and paused work items have not ended, so their transcripts stay until somebody cancels them.

*Alternative:* a query to work management on each pass needs no table, but a new operation in its `api`, and work items have no time of their end.

## Risks / Trade-offs

- [The database and its backups grow: each turn is stored once, so an attempt adds about the size of its conversation] → Retention, the limit for an entry, and the option of object storage.
- [Detection of secrets is best effort, so a transcript can hold one, also where a value was recognised late] → Few readers, retention, and the README says so.
- [Deleted content lives on in backups of the database] → The README says that the retention of backups is up to the operator.
- [A killed gateway loses calls] → Positions show gaps before a later call; a loss at the end of an attempt shows only as tool calls without a transcript.
- [The summary is written by the provider and is not the reasoning itself] → The README calls it a summary.
- [Hashes of tool calls do not match the transcript: arguments hold placeholders there, and results carry the untrusted marker] → Transcript and record are joined by the ID of the call, not by hash.

## Migration Plan

1. Upgrade the control plane. It adds the tables and takes reports without content.
2. Upgrade the gateway, then the workers. Content is stored from the first run of a new worker on; earlier runs have no transcript.

`dbos.application.version` stays the same. To roll back, return the processes in the opposite order; before the control plane, remove users with the role `auditor`, which the old release refuses. The tables can stay, but nothing deletes their content while the old release runs.
