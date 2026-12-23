# Proposal

## Why

Nothing tells a requester that somebody has already asked for the same result. Two work items then do the work twice and end in pull requests that conflict.

## What Changes

- Compare a new intent with the open work items of its repository, and point out those that ask for the same result.
- Let the requester decide whether to go on.

This was part of `specify-intents`. It is a change of its own because it happens at intake, before any agent runs.

## Capabilities

### New Capabilities

- `duplicate-detection`: pointing out open work that asks for the same result

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-work-management` (intake), the form for intents in `portal`.
- **Roadmap phase:** 3
- **Depends on:** nothing

## Open Questions

- What does joining a work item mean? A work item has one requester, who alone approves its specification.
- How are intents compared: by their words in the database, or by a model through the LLM gateway?
- Is the requester asked before the work item exists, or does the new one wait? Intents that arrive from an issue tracker have nobody waiting for an answer.
