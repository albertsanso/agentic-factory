# Proposal

## Why

Each step sends the whole conversation, and nothing shortens it. A long task ends when the context window is full or after 100 model calls, and its work is lost.

## What Changes

- Shorten a conversation before it fills the context window.
- Keep the task, the decisions and the open points.

## Capabilities

### New Capabilities

- `conversation-compaction`: keeping long agent conversations within the context window

### Modified Capabilities

None.

## Impact

- **Affected:** `Agent`, `CompletionRequest`, `AnthropicModelProvider`. Claude offers server-side compaction in beta, which must be evaluated first.
- **Roadmap phase:** 1
- **Depends on:** nothing
