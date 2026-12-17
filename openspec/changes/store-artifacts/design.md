# Design

## Context

Today the outputs of a run live on its row (see proposal.md - Why):

```
 worker: Agent answers {outcome, output (free Markdown), ...}  --finish-->  control plane
 execution: SandboxService.diff (<= 5 MB, valid UTF-8)        --collect-->  control plane
                                                                             |
 agent_execution.run.output   text   overwritten by each round of a stage    |
 agent_execution.run.patch    text                                           |
 agent_execution.imported_change.patch  text (branch of a pull request)      v
                                         StageResults -> governance, change delivery
 tool gateway: every MCP request -> POST /run-grants -> grant with the whole patch
```

Constraints that shape the approach:

- Every state change and its `DomainEvent` are written in one transaction, through the outbox. Anything an event refers to must exist when the event is delivered.
- Each context owns a PostgreSQL schema with its own Flyway history, listed in `PlatformConfiguration`.
- The module plan puts the artifact store in `asf-knowledge`, which runs inside the control plane in phase 1 and gets its own runtime in phase 2, with `asf-knowledge-adapter-s3`.
- The worker already asks the model for a structured answer and allows `MAX_UNUSABLE_ANSWERS` (2) before the run fails. A failed run is a failed stage, and a failed stage blocks the work item, which people can answer, retry or cancel (work-item-recovery).

## Goals / Non-Goals

**Goals:**

- One place that holds every output of every round, immutable, which later changes (`specify-intents`, `add-review-agents`, `build-context-packs`, `keep-agent-transcripts`) add types to.
- Governance and change delivery keep their behaviour: they read the latest outputs, as today.
- A tool call no longer carries the change set.

**Non-Goals:**

- Bytes that are not valid UTF-8, and changes over 5 MB: `keep-changes-byte-exact`.
- Transcripts: `keep-agent-transcripts`.
- Object storage, and a runtime of its own for knowledge: phase 2.
- Deleting artifacts. Retention arrives with transcripts.

## Decisions

### 1. PostgreSQL now, behind a content port addressed by SHA-256

```
 knowledge.artifact          (id, work_item_id, stage, type, version, run_id, attempt,
                              schema_version, sha256, size, created_at)
                              unique (work_item_id, type, stage, version)
 knowledge.artifact_content  (sha256 primary key, content bytea)
            ^
            | ArtifactContent port (core/domain/port)
            +-- PostgreSQL adapter, phase 1   (in -persistence)
            +-- asf-knowledge-adapter-s3, phase 2, same keys
```

The artifact row, its content and the event that announces it are written in one transaction, so a delivered event never points at missing content. Content is keyed by its SHA-256: storing the same bytes twice stores them once, a row can never be changed to point at other content without changing its hash, and the key is the same one `CodeChange.digest()` already computes for change sets. The schema `knowledge` is added to the list in `PlatformConfiguration`.

*Alternative:* object storage from the start. Rejected for phase 1: a second system breaks the single transaction (an upload that is not committed, or a commit whose upload failed, needs cleanup), adds a container to every test, and buys nothing at today's sizes (reports in kilobytes, change sets of at most 5 MB).

### 2. New `asf-knowledge` modules, hosted by the control plane

`asf-knowledge-api` (artifact records and `ArtifactStore`), `asf-knowledge-core` (package `artifact`: the aggregate, commands, queries, schema validation), `asf-knowledge-persistence` (schema `knowledge`) and `asf-knowledge-adapter-api` (in-process implementation of the api). The control-plane runtime registers the handlers and wires the in-process adapter; no `-client` or `-rest-api` until phase 2. `asf-agent-execution-core` uses `asf-knowledge-api` only, so phase 2 swaps the adapter for a client without touching it.

*Alternative:* keep artifacts in `asf-agent-execution`, which owns runs. Rejected: plans, specifications and context packs are not run data, and the extraction in phase 2 would have to split a context.

### 3. Each round adds a version; readers take the latest

A stage that runs again for the same work item stores version n+1 of each artifact it produces; earlier versions stay. `StageResults` answers from the artifacts: the latest report of each stage, in the order they were written, and the latest change set. Its record types keep their fields, so `Evidence`, `RiskAssessor`, `OpenGateCommandHandler`, `PullRequestDescription`, `DeliverChangeCommandHandler` and `CheckPullRequestCommandHandler` do not change behaviour. An imported change (the branch of a pull request) is a change set like any other, produced by delivery instead of a run.

### 4. Reports are checked twice: by the worker, then by the control plane

```
 worker: model answer --(schema of the report type)--> invalid? counts as unusable answer
                                                       (same MAX_UNUSABLE_ANSWERS, no new counter)
                         |
                         v  finish run
 control plane: validate again --> invalid? run fails: "report of type T breaks its schema: <error>"
                                   -> StageFailed -> work item blocked (as today)
```

The worker can be wrong or out of date, so the control plane does not trust its check; storing an artifact always validates it. Both use the same schema, which the worker receives with its claim, as it receives the prompt today. A report the agent cannot repair is not a new kind of failure: it blocks the work item as every failed run does, and people answer or retry it as usual.

*Alternative:* a separate repair round driven by the control plane. Rejected: it duplicates the loop the worker already has, and costs a new attempt for a formatting fault.

### 5. Run grants carry a reference to the change set

```
 grant (every MCP request): ..., start = {baseCommit, sha256, threeWay}, workspaceOpened, ...
 first tool call only:
   tool gateway --GET /run-grants/start (run token)--> control plane: content for that attempt
   tool gateway --POST /sandboxes {spec, patch}-------> execution (unchanged in this change)
```

`FindTokenGrantQueryHandler` no longer loads the patch. The new endpoint resolves the run token to its attempt and returns only that attempt's starting change set, so the tool gateway cannot ask for another; it gets a rule in the control plane's `SecurityConfiguration` for the tool gateway only. The patch still travels as a JSON string to execution; `keep-changes-byte-exact` turns both steps into `application/octet-stream`.

*Alternative:* execution fetches the content itself. Rejected: execution makes no outbound calls today, and the host that runs sandboxes should not gain a path to the control plane.

### 6. A schema per artifact type, published like agents and workflows

```
 config/artifact-types/<type>/<version>.json     JSON Schema, read only by the control plane
          | published at startup, immutable, highest version wins
          v
 knowledge: artifact_type (type, version, schema, content hash)
          ^                                   |
 config/agents/<role>/<version>/agent.yaml    |  claim of a run: the schema of the
   produces: {type, version}  ----------------+  type its agent version produces
```

Readers depend on a type, not on the agent that wrote it: findings from a Reviewer and from a Security agent have one shape, so governance and `add-review-agents` read either the same way. The control plane publishes types before agents, and refuses an agent version that names a type or version that is not published, as it refuses an unknown tool. A published type version whose content changed stops the start, as for agents. The worker gets the schema with its claim, next to the prompt, and passes it to the model as the shape of the report.

*Alternative:* the schema inside each `agent.yaml`. Rejected: two agents writing the same type could give it two shapes, and every reader would have to know which agent wrote an artifact.

## Risks / Trade-offs

- [Content in PostgreSQL grows the database and its backups] -> Content is deduplicated by hash; phase 2 moves it to object storage behind the same port. Watch the size of `artifact_content` in observability.
- [A schema change breaks reports of running work items] -> Each artifact records its `schema_version`; a published type version never changes (decision 6), and an agent version keeps the type version it names, so a work item pinned to an agent version keeps its schema.
- [Tool gateway asks for the content on the first call while the control plane is unreachable] -> The first tool call fails as a sandbox failure does today; the attempt is retried under the existing rules.
- [Readers of `StageResults` rely on its order and on "latest"] -> The existing tests of governance and change delivery stay unchanged and must pass against the new implementation.

## Migration Plan

**Release 1** (all five processes together, as their contracts change):

1. Flyway creates the `knowledge` schema and, in the same history, runs a one-time migration that copies what exists into artifacts, each as version 1 (earlier rounds were overwritten, so there is at most one per run):
   - `run.output` becomes an artifact of type `legacy-report`, which has no schema, so it never fails validation;
   - `run.patch` and `imported_change.patch` become change sets, hashed with PostgreSQL's `sha256()`.

   It runs after `agent_execution`, as the order of the schema list in `PlatformConfiguration` guarantees, and before the control plane serves anything, so no new output is copied twice. It is the one migration that reads another context's tables, and it does so once.
2. The control plane publishes the artifact types, stores new outputs as artifacts and reads only artifacts (`StageResults`, the patch download, the run grant, the new endpoint). It still writes `run.output`, `run.patch` and `imported_change.patch` as well.

**Release 2:** stop writing the old columns and drop them.

Rollback of release 1 is a redeploy of the previous version: the old columns are still complete. Runs that finish while rolled back write only the old columns, and Flyway does not run the migration again on the next upgrade. So the copy skips rows that already have an artifact, and the same SQL ships as a script that an operator runs after upgrading again; the README says so.
