# Proposal

## Why

What an agent did during a run can only be pieced together from the logs of three processes. The run trace screen (06 in the [mockups](../../../docs/requirements/portal-screens.md)) shows every step, with its cost and the reason when policy denied it.

## What Changes

- Show the steps of a run in order: context, model calls, tool calls, policy decisions and results.
- Show duration, tokens, cost against budget, and calls per run.
- Download a trace, and replay a run without touching its work item.

## Capabilities

### New Capabilities

- `run-trace`: inspecting, exporting and replaying single agent runs

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-agent-execution` (steps of a run, new endpoints), `asf-agent-worker-core` (reports its steps), the web portal.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`, `record-audit-trail`, `add-run-budgets`, `keep-agent-transcripts`
- **Content:** prompts, answers and tool content come from transcripts (`keep-agent-transcripts`): only people who may see the work item's repository, and auditors, may read them, and they expire a configured time after the work item ends.
- **Boundary:** `add-observability` shows operators where time goes, without content. This change shows reviewers the content of one run.

## Open Questions

- Does "Replay run" call the model again, or only play back the recorded answers? The spec assumes new model calls, which cost money.
