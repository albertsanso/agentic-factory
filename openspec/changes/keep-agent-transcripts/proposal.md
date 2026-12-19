# Proposal

## Why

The conversation of a run is gone when the run ends. Nobody can see why an agent took a decision, and the content of tool calls is deliberately not recorded, so a run cannot be examined after the fact. `record-audit-trail` and `trace-agent-runs` need this content, and both ask who may read it and for how long.

## What Changes

- The LLM gateway reports the content of each answered model call, after redaction, with the usage it already reports: the turns that are new since the last answer, and the answer. The transcript of an attempt is the ordered series of these.
- The worker names the attempt with each model call, which the gateway does not know today.
- The gateway asks the model for a summary of its reasoning, which the provider leaves out by default, and the transcript holds it.
- Secrets that the model writes itself are replaced in the transcript, but not in the conversation.
- Operators, and users with the new role `auditor`, may read transcripts. Nobody else may. An auditor reads all work and changes nothing.
- Transcripts are deleted 90 days after their work item is done or cancelled; the time is configurable.
- Tool-call records still hold no content; the content of tool calls is stored only in transcripts, under their access rules.

Not in this change:

- Access for people who may see the repository of a work item. The factory does not know yet who may see which repository, and requesters read all work. The change that introduces this can widen the access.
- Entries for shortened conversations. `compact-long-conversations` adds them together with the shortening.

## Capabilities

### New Capabilities

- `run-transcripts`: the stored conversations of run attempts

### Modified Capabilities

- `tool-governance`: the content of tool calls reaches storage inside transcripts, under their access rules
- `service-authentication`: API users can have the role auditor

## Impact

- **Affected:** `Agent` in the worker and `CompletionRequest` (attempt); `AnthropicModelProvider`, `Redactor`, `CompleteConversationCommandHandler` and `UsageRecorder` in the LLM gateway; `ModelCallUsage` and the storage of model calls in `asf-agent-execution`, with a new endpoint to read transcripts; `ApiUsers`, `SecurityConfiguration` and a scheduled deletion in the control plane; `scripts/identities.sh`. `asf-knowledge` is not affected: transcripts are not artifacts (see the design).
- **Upgrade:** the control plane first, then the LLM gateway, then the workers.
- **Roadmap phase:** 1
- **Depends on:** `store-artifacts`, `redact-model-traffic`
- **Depended on by:** `record-audit-trail`, `trace-agent-runs`
