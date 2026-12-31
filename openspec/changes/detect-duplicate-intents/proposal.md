# Proposal

## Why

Nothing tells a requester that somebody has already asked for the same result. Two work items then do the work twice and end in pull requests that conflict.

## What Changes

- Compare a new intent with the open work items of its repository, and point out those that ask for the same result.
- Let the requester decide whether to go on, or to open the existing work instead. Nobody is added to a work item.
- Compare words, without a model. Rewordings are missed.
- Ask before the work item exists. Intents that are submitted are accepted as before.

This was part of `specify-intents`. It is a change of its own because it happens at intake, before any agent runs.

## Capabilities

### New Capabilities

- `duplicate-detection`: pointing out open work that asks for the same result

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-work-management` (intake; one new endpoint, `POST /intents/similar`), `asf-control-plane-runtime` (access rule and wiring), the form for intents in `portal`.
- **Roadmap phase:** 3
- **Depends on:** nothing
