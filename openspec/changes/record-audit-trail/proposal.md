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
- **Depends on:** `add-agent-registry`, `add-risk-gates`, `govern-tool-calls`, `meter-model-usage`

## Open Questions

- How long must records be kept, and may they contain full conversations?
