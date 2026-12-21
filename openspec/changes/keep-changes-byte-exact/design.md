# Design

## Context

See proposal.md - Why. Where a patch is a string today:

```
 execution            Processes decodes stdout -> SandboxService refuses U+FFFD and > 5 MB -> Changes
    | GET /sandboxes/{run}/{attempt}/changes       JSON ChangeSet
    v
 control plane        RunChanges --> artifact change-set@1.0.0 = JSON {baseCommit, patch, threeWay}
    |                            \-> run.patch, imported_change.patch (text; written, no longer read)
    |                 readers: governance (PatchReader, digest), delivery (GitWorkspace), download
    | POST /runs/{id}/attempts/{n}/start           JSON CodeChange
    v
 tool gateway         Workspace
    | POST /sandboxes                              JSON SandboxSpec with ChangeSet
    v
 execution            git apply, patch on stdin as UTF-8
```

Constraints:

- **The artifact is the source.** Since `store-artifacts`, every reader gets the change from the artifact store. The text columns are only written, so that the release before artifacts could be restored.
- **The stored form cannot hold raw bytes.** The content of a `change-set@1.0.0` is JSON. A published type version never changes, and stored artifacts are immutable.
- **The old columns must stay `text`.** `knowledge/V2__backfill_artifacts.sql` reads `run.patch` and `imported_change.patch`, and Flyway runs all of `agent_execution` before it. A migration there that drops the columns breaks every fresh installation, and one that makes them `bytea` makes V2 copy `\x...` text on an upgrade that skips a release. V2 has been released, so its checksum is fixed.
- **Attributes are there already.** Each change-set artifact carries `baseCommit` and `threeWay` as attributes next to its content.
- **One release for all processes.** `deploy/upgrade.sh` drains the workers and replaces the other four processes together, so internal contracts may change.

## Goals / Non-Goals

**Goals:**

- No step between `git diff` and `git apply` decodes a patch.
- The compiler, not care, prevents a patch from becoming a string or base64 again.
- No database migration.

**Non-Goals:**

- Agents that edit non-UTF-8 files with `edit_file` or `write_file`: `edit_file` keeps refusing them, so that it cannot damage them. Agents change such files with commands in the sandbox, whose output stays text.
- Streaming patches. They are held in memory, as today.
- Dropping the old columns.
- Object storage (phase 2).

## Decisions

### 1. A value type `Patch` in the platform kernel

`Patch` holds the bytes privately and offers `of(byte[])`, `bytes()` (a copy), `size()`, `isBlank()` (ASCII white space only, what delivery asks today), and `equals`/`hashCode` by content. `toString` gives the size only, so that a patch does not reach a log. `Changes`, `ChangeSet`, `CodeChange`, `RunChanges` and `ImportedChange` and the `Workspace` port of delivery hold a `Patch` in place of the `String`.

The kernel is the right place because the contracts of two contexts (`asf-execution-api`, `asf-agent-execution-api`) and the cores behind them need it.

`CodeChange.digest()` hashes the base commit, a zero byte and the bytes of the patch. For valid UTF-8 this is what it computes today, so approvals keep their value.

*Alternative:* `byte[]` in the records. Rejected: records compare arrays by identity, which silently breaks equality, and Jackson writes them as base64 without a word.

*Alternative:* keep strings and decode as ISO 8859-1, which is reversible. Rejected: one encoder with the usual default in between corrupts the change again, and nothing would show it.

### 2. `change-set@2.0.0`: the content is the patch

```
             1.0.0 (stays readable)                       2.0.0 (written from now on)
 content     {"baseCommit":..,"patch":"..","threeWay":..}  the bytes of the patch
 attributes  baseCommit, threeWay                          baseCommit, threeWay
 schema      checks the content                            checks the attributes
```

A type whose content is not JSON says so in its schema with the keyword `x-content-media-type`, here `text/x-diff`. JSON Schema allows unknown keywords, so publishing needs no new file format. When it stores an artifact of such a type, `StoreArtifactCommandHandler` validates the attributes, as a JSON object of strings, against the schema, and leaves the content alone. The schema of 2.0.0 requires a non-empty `baseCommit` and a `threeWay` of `"true"` or `"false"`, and nothing else.

`StageReports.changes` chooses by the `schemaVersion` of the artifact: 1.0.0 parses the JSON, 2.0.0 takes content and attributes. Any other version is an error. The SHA-256 of the artifact is now that of the patch, so provenance names something that people can compute from a download.

*Alternative:* base64 in the JSON. Rejected by the proposal: a third more bytes, and every reader decodes.

*Alternative:* skip validation for change sets in code. Rejected: the store would know the types of other contexts by name.

### 3. The old columns are left alone

Agent execution stops writing `run.patch`, `run.base_commit` and `imported_change`. No reader is left, and a text column cannot take the bytes. `Run` no longer holds its changes, and `RunRepository.importChange` goes; the artifact ID already makes an import idempotent. The tables, their old rows and the backfill stay as they are, for upgrades that skip a release. `run.output` is not touched.

*Alternative:* make the columns `bytea`, or drop them. Rejected: both break installations, see Constraints. Dropping them needs a new baseline of the migrations and is a change of its own.

### 4. Raw bodies, with the facts in headers

| Step | Request | Response |
| --- | --- | --- |
| Collect | `GET /sandboxes/{run}/{attempt}/changes` | 200 `application/octet-stream` with `X-Base-Commit`; 204 if the sandbox is gone |
| Fetch the start | `POST /runs/{id}/attempts/{n}/start`, token in a JSON body as today | 200 `application/octet-stream` with `X-Base-Commit`, `X-Three-Way`; 204 if there is none; 409 as today |
| Create | `PUT /sandboxes/{run}/{attempt}?repository=<name>`, body `application/octet-stream`; with a start also `X-Base-Commit`, `X-Three-Way` | 204 |
| Download | `GET /work-items/{id}/changes` | 200 `text/x-diff` without a charset, headers as today |

- `PUT` replaces `POST /sandboxes`: the caller chooses the ID, and creating again replaces. Without `X-Base-Commit` the sandbox starts from the head of the repository, and a body is refused with 400. The rule in the `SecurityConfiguration` of execution moves with it: tool gateway only.
- **An empty patch is not "no change".** Clients decide by the status code and by `X-Base-Commit`, never by an empty body, which `RestClient` returns as null.
- Clients accept `application/problem+json` too, so that the reason of a refusal still arrives.
- The download loses `charset=UTF-8`, which would be false. `curl` and `git apply` do not look at it.

*Alternative:* `multipart/form-data` for the creation. Rejected: more parsing, and limits of its own in Tomcat, for two short values.

### 5. Processes return bytes; text is decoded where it is text

`Processes.capture` keeps head and tail as bytes. The runtime port gets a second way to run a program, which takes bytes on stdin and gives stdout as bytes with a flag for truncation; only the Git commands of `SandboxService` that carry a patch use it. Agents' commands keep `Program` and `ProgramResult` with strings and the "bytes omitted" marker. That marker must never be in a patch, so truncated raw output is an error and not a value. The check for U+FFFD goes.

In `GitWorkspace` the result of `git diff` stays bytes, and its reader stops keeping output beyond the limit, but reads to the end so that Git does not block. Today it reads the whole diff into memory before it checks the size. `nonUtf8Files` goes.

### 6. `PatchReader` reads bytes one to one

Governance must not call a legacy file unreadable, which means tier 3. `PatchReader` decodes the patch as ISO 8859-1, where each byte is one character, for structure only. Two traps follow from this:

- **Line ends in hunk headers.** `.` in a Java pattern does not match U+0085, and the UTF-8 form of characters such as `Å` holds the byte `0x85`. A hunk header that quotes such a line would become unreadable. The pattern for hunk headers needs `DOTALL`.
- **Paths.** A sandbox can set `core.quotePath` to false, and then a header holds a raw path. The bytes of an unquoted path are decoded as strict UTF-8; if they are not valid, the patch is unreadable and gets the highest tier, as rules could not match the path reliably. Quoted paths are decoded as today.

### 7. One setting, read by two processes

`asf.max-change-size` (`ASF_MAX_CHANGE_SIZE`, default `20MB`) is a Spring `DataSize`, so 1 MB is 1,048,576 bytes. Execution applies it when it collects a change, the control plane when it imports a branch. `deploy/compose.yaml` passes the same variable to both, and the README says to set both alike. Both refuse to start outside 1 KB to 100 MB: a patch is held in memory several times per run, and 100 MB keeps far from the limit of a `bytea` value (1 GB).

20 MB was the owner's decision. The receiving side does not check again: only authenticated processes of the factory send patches, and those come from a side that has checked. A limit that is lowered does not stop work that starts from a larger change, but the next collection does.

*Alternative:* the control plane sends the limit with the request to collect. Rejected: execution would no longer limit by itself what it takes from a sandbox.

## Risks / Trade-offs

- [A process with a small heap runs out of memory: a 20 MB patch is held two or three times per run that ends at the same moment] → The limit can be lowered. An end-to-end test moves a change over 5 MB through all processes.
- [Change sets are cumulative, so the database grows by up to 20 MB per round of a work item] → Content is stored once per SHA-256; most changes are kilobytes.
- [The library for JSON Schema objects to the unknown keyword] → The first task on artifact types tests this. The schema file is not released before that.
- [Strings stay correct in tests that use ASCII only, and hide a missed conversion] → Tests on every step use a file with the byte `0xE9`, and one test sends it through all five processes.
- [An error of execution is lost because the client asks for bytes] → Client tests for each error status compare the reason.

## Migration Plan

1. Deploy all processes together with `deploy/upgrade.sh`, and `config/artifact-types/change-set/2.0.0.json` with the control plane. There is no database migration, and open workflows need not finish: `dbos.application.version` stays the same.
2. Change sets stored before stay as they are and are read as version 1.0.0.

**Going back:** redeploy the previous release. It cannot read a `change-set@2.0.0`, so work items that stored one since the upgrade must be done or cancelled first. Going back to a release from before artifacts is no longer possible without losing the changes collected since, as the old columns are not written any more.
