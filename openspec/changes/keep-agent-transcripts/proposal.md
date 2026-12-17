# Proposal

## Why

The conversation of a run is gone when the run ends. Nobody can see why an agent took a decision, and the content of tool calls is deliberately not recorded, so a run cannot be examined after the fact.

## What Changes

- Store the conversation of each run attempt as a transcript artifact, after redaction.
- Limit who may read transcripts and how long they are kept.

## Capabilities

### New Capabilities

- `run-transcripts`: the stored conversations of run attempts

### Modified Capabilities

- `tool-governance`: arguments and results of tool calls reach storage inside transcripts, which the requirement to record no content forbids today

## Impact

- **Affected:** the agent worker or the LLM gateway, whichever hands the conversation to the control plane (neither has a database); `asf-knowledge` (artifact); `trace-agent-runs`, which can show them.
- **Roadmap phase:** 1
- **Depends on:** `store-artifacts`, `redact-model-traffic`

## Open Questions

- Does the worker or the LLM gateway send the transcript?
- How long are transcripts kept, and who may read them?
