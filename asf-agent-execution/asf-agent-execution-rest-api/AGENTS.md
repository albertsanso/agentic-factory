# asf-agent-execution-rest-api

HTTP side of the run interfaces, plus the patch download and the usage report.

## Contents

- `RunController`: `/runs/claim`, lease, `succeeded`, `failed`, `defects-found`
- `RunAccessController`: `POST /run-grants`, workspace, `POST /runs/{id}/attempts/{attempt}/start` (the change set that the attempt starts from, for the tool gateway only: the raw patch with `X-Base-Commit` and `X-Three-Way`, 204 if there is none; 409 if the token is not that attempt's)
- `POST /runs/{id}/attempts/{attempt}/start/merge`: as `/start`, what is merged into it for a run that resolves a conflict: the ancestor and the change to merge in one body, with `X-Ancestor-Length`; 204 if there is nothing
- `ModelCallController`: `PUT /runs/{id}/model-calls/{callId}`
- `ToolCallController`: `POST /runs/{id}/attempts/{attempt}/tool-calls`, `PUT .../tool-calls/{toolCallId}/outcome` (also stores the egress requests of the report)
- `AgentController`: `GET /agents` (requesters, operators, auditors), `POST /agents/{role}/releases` (operators; 201, or 409 with the reason), `GET /agents/{role}/releases` (operators, auditors); canaries: `POST /agents/{role}/canaries` and `POST /agents/{role}/canaries/{id}/withdraw` (operators), `GET /agents/{role}/canaries` (operators, auditors). `GET /agents` names the version in canary and never its repositories, as it is open to those outside their projects
- `AgentOverviewController`: `GET /agent-versions`, `GET /agents/{role}` and `GET /agents/{role}/canaries/{id}/comparison` (operators, auditors; they name repositories), `GET /agent-decisions` (operators)
- `AgentVersionController`: `POST /agent-version-checks`, `POST /agents/{role}/versions` (201, 400 with the problems, 404 for an unknown base, 409 if equal to a published one), `POST /agents/{role}/versions/{version}/approve` and `/decline` (operators), `GET /agents/{role}/versions/{version}` with the prompt (operators, auditors)
- `UsageController`: `GET /work-items/{id}/usage`, which also shows the agent versions of the work item and of each run, and the task of each run
- `TranscriptController`: `GET /runs/{runId}/transcript`, for operators and auditors only (rule in `SecurityConfiguration`); it records the read (`TranscriptRead`) before it returns content, and fails without content if that cannot be recorded; an unknown run is 404 and records nothing
- `RunTraceController`: `GET /runs`, `GET /runs/{id}/trace` (not recorded, no content) and `GET /runs/{id}/steps/{kind}/{stepId}` (records `TranscriptRead` before it returns content), for operators and auditors only; `POST /runs/{id}/replays` (201, 404, 409 with the reason) and `POST /runs/{id}/stop` (204, 404, 409), for operators; answers the read models of `core` as they are; `GET /runs/{id}/trace/export` records one read and then writes `asf-run-trace/1` (`TraceExport`, format in `docs/run-trace-1.schema.json`), one attempt at a time
- `ChangesController`: `GET /work-items/{id}/changes`, the raw patch as `text/x-diff`, with `X-Base-Commit` and `X-Change-Digest`; change delivery pushes this same change
- `ReportController`: `GET /work-items/{id}/reports`, the latest report of each stage with its findings, marked as written by an agent; 404 for an unknown work item
- `ExternalToolController`: `GET /external-tools`, `POST /external-tools/{name}/approvals` and `/withdrawals` (204, 400, 403, 404, 409); for the tool gateway only `PUT /tool-servers/{server}/observation` and `GET /external-tool-definitions/{digest}`
- `ContextPackController`: `POST /runs/{id}/attempts/{attempt}/context-pack` (tool gateway; 409 if the claim has ended), `GET /work-items/{id}/context-packs` (operators and auditors)
- `Contract`: translates answers to the types in `api`

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A lost claim answers 409, nothing to do answers 204, usage or a tool call of an unknown run 404, as does the outcome of an unknown call.
- Tokens travel in the request body, never in the URL.
- Change these paths together with `asf-agent-execution-client`.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-agent-execution-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

`TraceExportTest`. Also covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
