# Design

## Context

See [proposal.md](proposal.md) for the motivation. Every step of a run is stored today, in tables of `agent_execution` and as artifacts:

| Kind of step | Source | Attempt known |
| --- | --- | --- |
| Context | `context_pack` | yes |
| Model | `model_call`, `model_usage`, `model_call_content` | only through the content, which expires |
| Tool | `tool_call`, allowed | yes |
| Policy | `tool_call`, denied; `egress_request`, refused | yes |
| Artifact | artifact store, by run | yes |

What shapes the approach:

- `run` holds the claim time of the latest attempt only, so the start and end of earlier ones are lost.
- The content of a tool call is only in the transcript: its arguments in the answer that asked for it, its result in the new turns of the next call. The ID of the model's call joins them.
- Each read of a transcript writes an entry to the journal, which only grows.
- A run of a whole stage does not store what it started from: every attempt takes the newest change set, or the head of the repository. Only a run of a task is pinned (`RunStart`). The context pack names the commit, and the current version of every role with a sandbox has one.
- Trials and proposals show how a run lives without a work item: an ID of its own stands for one, no pin, and an end event that no workflow follows.
- `agent-execution` does not use governance, which knows the budgets and uses `RunCosts`.

## Goals / Non-Goals

**Goals:**

- One definition of the steps of a run, for the page and the export.
- Watching a run costs few queries and leaves no trace in the journal.
- A replay can reach nothing that the original run could.

**Non-Goals:**

- A table of steps, or events for them. It would hold a second time what is stored already.
- An identical result of a replay. A model answers differently each time.
- Changes to workflows, the workers, the gateways or `dbos.application.version`.

## Decisions

### 1. Steps are computed, and two gaps are closed

`RunTrace`, pure, merges the rows of the sources into steps, ordered by attempt, time and then a fixed order of kinds. The time of a model step is that of its answer, of a tool step its admission, so a tool call always follows the answer that asked for it. `FindRunTraceQuery` reads each source once per run.

The next migration of `agent_execution` adds:

- `run_attempt` (run, attempt, `claimed_at`, `ended_at`), written by `RunRepositoryJpa.save` from `RunStartedEvent` and `AttemptEndedEvent`, in the transaction of the run, as it does for `sandbox_removal`. How an attempt ended follows from the run: every attempt but the last lost its lease.
- `model_call.attempt`, nullable, from the content part of the report, which names the attempt also when it is omitted.

It fills the latest attempt of each run from `claimed_at` and `ended_at`, and the attempt of a model call from its content, or 1 if the run had one attempt. What stays null is shown apart. An attempt without a start counts from its first step, and says so.

The duration of a run adds up its attempts; one without times makes it unknown, not shorter.

*Alternative:* the worker reports its steps, as first proposed. It knows neither cost nor refusals, a dying worker would lose the last steps, and all workers would have to be replaced.

### 2. The list of steps has no content

`GET /runs/{id}/trace` is polled and so must not be a read of the transcript. It holds kinds, times, names of tools, sizes, decisions with their reasons, tokens and cost, and the parts of a context pack: what provenance and context packs show already. So a step says `edit_file` and not which file; the mockup shows the path, which is an argument.

`GET /runs/{id}/steps/{kind}/{stepId}` returns the content of one step. It pushes `RecordTranscriptReadCommand` before it does, also for an artifact.

| Kind | Content |
| --- | --- |
| Model | new turns, summary of the reasoning, text, tool calls; the system prompt in the first one |
| Tool, policy | arguments and result, found by the ID of the call in the transcript of the attempt |
| Artifact | the report or the patch |
| Context, refused request | none, so there is nothing to ask for: the list has all of it, and the pack itself is in the first model step |

Each text is cut after 100,000 characters by the server, which says how many there were. Missing content has one of these reasons: deleted after the retention, omitted with its reason, not recorded (an old worker, a lost report, a call without an ID), or not sent to the model yet.

Every opened step is an entry, also for the same person and run. That is what the requirement of `audit-trail` asks for.

*Alternative:* one entry per person, run and hour. Fewer entries, but it weakens the audit trail to save rows. It can still come, as a change of that requirement.

### 3. Operators and auditors only, for all of it

Reasons of denials name rules and paths, and a trace names repositories. Provenance and context packs have the same readers. Both roles see all projects, so `/runs/**` needs no `ProjectSeparation`. The portal shows requesters the runs of a work item as today, without links.

### 4. The API

| Request | Who | Answer |
| --- | --- | --- |
| `GET /runs?role=&status=&repository=&purpose=&before=` | operator, auditor | 50 runs, newest first, with cost; `next` for the following page |
| `GET /runs/{id}/trace` | operator, auditor | the run, what it belongs to, how and why it ended, totals, attempts with steps, its replays, whether it can be replayed and why not |
| `GET /runs/{id}/steps/{kind}/{stepId}` | operator, auditor | decision 2 |
| `GET /runs/{id}/trace/export` | operator, auditor | decision 5 |
| `GET /runs/{id}/budget` | operator, auditor | governance: budget of the run and its cost |
| `POST /runs/{id}/replays` | operator | 201 with the ID, 404, 409 with the reason |
| `POST /runs/{id}/stop` | operator | 204; 409 for a run that is no replay or has ended |

A page is keyed by the request time and the ID of its last run, with an index on both. The cost of its runs is one query. A run names a work item only if its purpose is work; otherwise it names the evaluation run, the proposal or the run that it repeats.

Governance serves the budget because it has it: `RunCosts.ofRun` tells the work item of a run, so agent execution needs no new dependency.

### 5. The export

One JSON document with `"format": "asf-run-trace/1"`: the answer of `/trace`, and per attempt the entries of the transcript. The content of an entry is a JSON string that holds the stored bytes, next to their SHA-256. An object, as in `GET /runs/{id}/transcript`, would be rendered anew and its hash would not match. `docs/run-trace-1.schema.json` describes the format, and a test holds an export to it.

What the run produced is named by type, size and hash only. The tools write the real value where the model wrote a placeholder, so a patch can hold a secret that no transcript has.

The read is recorded once, before the first byte. Then one attempt at a time is read and written, so that memory holds one.

### 6. A replay is a run with a purpose of its own

`RunPurpose.REPLAY`, with `run.replay_of` and `run.requested_by`. Its own ID stands for a work item, as for trials. It has no pin, so neither canaries nor the cost of a version see it, and it ends with `ReplayEnded` in place of the events that start workflows. `RequestReplayCommandHandler` copies stage, role, repository, instructions, plan task and agent version from the original, asks `PublishedVersion.whyNotUsable`, and pins the start.

**Start.** For a run of a task, its `RunStart`, that of a conflict included, as merges and change sets are found by their ID. For a run of a stage, `ReplayStart`, pure, takes:

1. the newest change set of the work item from before the run was requested;
2. otherwise the commit of the context pack of its last attempt that had one;
3. otherwise the base commit of the change set that the run itself made;
4. otherwise nothing: it cannot be replayed.

Both times come from the database, and a stage starts only after what it builds on is stored, so the order is reliable. An imported change can need a three-way merge, which `RunStart` cannot say today and `StageReports.startRef` answers with `false`: `run.start_three_way` holds it.

*Alternative:* store the start of every run from now on. It would leave out all earlier runs, and what is stored says the same.

**Earlier reports.** `StageReports.history` answers for a replay with the reports of the original work item from before the original was requested. Without them the Coder would repeat a rework round without the defects.

**Checks at the end.** `FinishRunCommandHandler` checks a specification against the criteria of the requirement and a plan against the specification, by work item. For a replay it asks with that of the original, and with the specification of that time. The results are stored under the ID of the replay.

**Budget.** `RunCosts.ofRun` names the run that is repeated. `CheckBudgetCommandHandler` gives a replay the run budget of the original's work item as it is at the first check, for run and total alike. The dialog shows that amount and what the original cost.

**Limits.** A partial unique index allows one unfinished replay per run. Replays wait in the queue like any run.

**Stopping** uses `CancelRunsCommand` with the ID of the replay. A cancelled run has no event, so the handler of the stop records `ReplayStopped`. It and `ReplayEnded` start the clock of the transcript in `TranscriptSweep`. `ReplayRequested`, `ReplayStopped` and `ReplayEnded` get journal entries, the first two with the name.

*Alternative:* `requestTrial`. It starts from a commit alone, without changes and reports, and `TrialEnded` belongs to evaluations.

### 7. The portal

- `/runs`: the list with its filters in the address. *Agent runs* in the navigation, for operators and auditors.
- `/runs/:id`: figures, steps and the selected step, which is in the address so that it can be shared. At 360 pixels the detail follows the list. A filter shows policy steps only.
- The first denied step is selected in the mockup by default. Here nothing is, as opening a step is recorded.
- The trace is polled at the pace of all pages until one minute after the run ended, as reports arrive late. Content of a step is not polled.
- *Download trace* and *Open step* say that the read is recorded. *Replay run* goes through `Decide`, with its cost and that nothing reaches the work item.
- Links from the runs and tasks of a work item, only for those who may follow them.
- Content goes through `Untrusted`, a patch through `Changes`.

## Risks / Trade-offs

- [A long run has up to 500 tool calls per attempt, and is polled] → No content, one query per source, all by index. A test holds a trace of 1,000 steps to a time.
- [Finding a tool call reads the transcript of an attempt, which can be tens of megabytes] → Only when somebody opens a step. If it is slow, entries can be searched from the call's time on.
- [Many opened steps fill the journal] → An entry is some hundred bytes, and few people read traces.
- [The commit that a replay starts from can be gone from the repository, as that of a branch that was rewritten] → The replay fails with that reason, which its trace shows; it costs nothing.
- [A replay is no proof: the model may answer differently, and a newer factory builds the context pack in another way] → The page says so next to both runs.
- [A replay takes a worker from real work] → One per run, operators only, and it can be stopped.
- [Code that switches on `RunPurpose` or takes every run for one of a work item] → Task 3.1 goes through each use; `FirstSliceTest` compares usage, provenance, figures and work item before and after a replay.

## Migration Plan

Replace the control plane only. The migration adds a table, nullable columns and indexes, and fills them from what is there; on a large installation the update of `model_call` takes the longest.

To go back, stop all replays first, then deploy the old release: it does not know the purpose `REPLAY` and could not load such a run. Ended replays are never loaded by it, as they belong to no work item. Runs of the time in between lack rows in `run_attempt` after the next upgrade, and show their attempts without times.
