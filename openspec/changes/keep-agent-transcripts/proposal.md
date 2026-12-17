# Proposal

## Why

The conversation of a run is gone when the run ends. Nobody can see why an agent took a decision, and the content of tool calls is deliberately not recorded, so a run cannot be examined after the fact. `record-audit-trail` and `trace-agent-runs` need this content, and both ask who may read it and for how long.

## What Changes

- The LLM gateway records each model call after redaction: the turns that are new since the previous call, and the answer. It sends them with the usage it already reports per model call, and each call is stored as one immutable artifact. The transcript of an attempt is the ordered series of these.
- A compaction of the conversation is recorded as its own entry, naming the earlier turns it replaced.
- People who may see the work item's repository, and auditors, may read its transcripts. Nobody else may.
- Transcripts are deleted a configured time after their work item ends.
- Tool-call records still hold no content; the content of tool calls is stored only in transcripts, under their access rules.

## Capabilities

### New Capabilities

- `run-transcripts`: the stored conversations of run attempts

### Modified Capabilities

- `tool-governance`: the content of tool calls reaches storage inside transcripts, under their access rules

## Impact

- **Affected:** `CompleteConversationCommandHandler` and `UsageRecorder` in the LLM gateway; the control plane's model-call endpoint and its read rules in `SecurityConfiguration`; `asf-knowledge` (artifact).
- **Roadmap phase:** 1
- **Depends on:** `store-artifacts`, `redact-model-traffic`
- **Depended on by:** `record-audit-trail`, `trace-agent-runs`

## Open Questions

- What is the default retention period after a work item ends?
- What does a compaction entry hold, once `compact-long-conversations` is designed?
