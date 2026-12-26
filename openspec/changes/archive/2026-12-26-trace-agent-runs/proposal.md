# Proposal

## Why

What an agent did during a run is recorded, but nobody can read it as one story: tool calls, costs, context packs, refused requests and transcripts are in separate answers of the API or only in the database. The run trace screen (06 in the [mockups](../../../docs/requirements/portal-screens.md)) shows every step, with its cost and the reason when policy denied it.

## What Changes

- Show the steps of a run in order: context, model calls, tool calls, refusals and results, for each attempt.
- Show duration, tokens, cost against budget, and calls per run.
- Find runs over all work, with those of evaluations and replays.
- Download a trace, and replay a run without touching its work item.

Not in this change:

- How long the model took to answer. The gateway does not report it; `add-observability` shows it in the traces of the operator.
- Playing back recorded answers. The trace shows them already, and playing them back would tell nothing about the agent.
- Replaying with another agent version or other instructions. Evaluations and canaries compare versions.
- Access for requesters: see **Content**.

## Capabilities

### New Capabilities

- `run-trace`: finding, inspecting, exporting and replaying single agent runs

### Modified Capabilities

None. Reading a step or an export is reading a transcript, under the rules of `run-transcripts` and `audit-trail` as they are.

## Impact

- **Affected:** `asf-agent-execution` (times of attempts, attempt of a model call, new endpoints, replays), `asf-knowledge` (artifacts by run, without content), `asf-governance` (budget of a run), `asf-control-plane-runtime`, the web portal. The other processes stay as they are: all steps are recorded today, so the worker need not report them.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`, `record-audit-trail`, `add-run-budgets`, `keep-agent-transcripts`
- **Content:** prompts, answers and tool content come from transcripts (`keep-agent-transcripts`): only operators and auditors may read them, and they expire a configured time after the work item ends. The whole trace follows the same rule, like provenance and context packs. Requesters keep the runs and costs on the page of their work item.
- **Boundary:** `add-observability` shows operators where time goes, without content. This change shows the content of one run to those who may read its transcript.
- **Decided:** a replay calls the model again and costs money, up to the budget of the run that it repeats. Only operators start one.
