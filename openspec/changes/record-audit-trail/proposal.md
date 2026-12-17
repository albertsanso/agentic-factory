# Proposal

## Why

The run table keeps results but not which prompt, agent version or model produced them, nor the conversation. A question such as "why was this line written" (UC-12) has no answer.

## What Changes

- Keep an append-only audit trail of runs, model and tool calls, and decisions.
- Trace a change back to its intent.

## Capabilities

### New Capabilities

- `audit-trail`: append-only record and provenance of changes

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-governance-core` (audit), `asf-platform-messaging`.
- **Roadmap phase:** 1
- **Events:** delivered events are removed from the outbox after a retention period (`harden-event-delivery`), so the trail must copy them through a `Subscription` before they expire.
- **Depends on:** `add-agent-registry`, `add-risk-gates`, `govern-tool-calls`, `meter-model-usage`, `keep-agent-transcripts`
- **Content:** the trail keeps hashes and links, not conversations. The content lives in transcripts (`keep-agent-transcripts`), under their access and retention rules.

## Open Questions

- How long must records be kept?
