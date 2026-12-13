# Proposal

## Why

Stages exchange free text and a patch in the run table. Reports follow no schema, a patch over 5 MB or with invalid UTF-8 fails the run, and conversations are not kept.

## What Changes

- Store versioned artifacts: plans, reports, change sets and transcripts.
- Validate each type against a schema.
- Remove the size and encoding limits of patches.

## Capabilities

### New Capabilities

- `artifact-store`: typed, versioned outputs of agent runs

### Modified Capabilities

None.

## Impact

- **Affected:** `CodeChange`, `StageOutput`, `RunChanges`, `StageReport`, `SandboxService.changes`; new `asf-knowledge` modules (artifact).
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Object storage from the start, or PostgreSQL until phase 2?
