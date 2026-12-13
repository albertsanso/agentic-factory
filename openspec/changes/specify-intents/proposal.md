# Proposal

## Why

The text of an intent goes straight to the Coder. No one clarifies it, writes acceptance criteria or checks whether the same request already exists, so vague requests lead to wrong code.

## What Changes

- Classify intents and detect duplicates.
- Add an Analyst that writes a specification with acceptance criteria, and asks when something is unclear.
- Add an Architect for design notes on larger changes.

## Capabilities

### New Capabilities

- `intent-specification`: turning an intent into an approved specification

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-work-management-core` (intake), `asf-work-management-adapter-classifier`, `config/agents/`.
- **Roadmap phase:** 3
- **Depends on:** `add-risk-gates`, `store-artifacts`, `route-models-by-role`
