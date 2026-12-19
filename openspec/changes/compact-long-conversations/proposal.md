# Proposal

## Why

Each step sends the whole conversation, and nothing shortens it. A long task ends when the context window is full or after 100 model calls, and its work is lost.

## What Changes

- Shorten a conversation before it fills the context window.
- Keep the task, the decisions and the open points.
- Record the shortening in the transcript of the attempt: an entry names the earlier turns that were replaced and holds what replaced them, and those turns stay in the transcript.

## Capabilities

### New Capabilities

- `conversation-compaction`: keeping long agent conversations within the context window

### Modified Capabilities

None.

## Impact

- **Affected:** `Agent`, `CompletionRequest`, `AnthropicModelProvider`. Claude offers server-side compaction in beta, which must be evaluated first.
- **Roadmap phase:** 1
- **Depends on:** `keep-agent-transcripts`
- **Transcripts:** `keep-agent-transcripts` orders entries by the position of a turn in a conversation that only grows. The design of this change has to say how positions continue after a shortening, and adds a delta for `run-transcripts`.
