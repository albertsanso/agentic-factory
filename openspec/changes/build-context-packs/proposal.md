# Proposal

## Why

Agents start every run without knowledge of the repository. They search it again with shell commands each time, and do not know the team's standards, decisions or earlier runs.

## What Changes

- Index repositories and documents.
- Give each run a ranked set of relevant context within a token limit.
- Let agents search the index.

## Capabilities

### New Capabilities

- `context-packs`: selecting knowledge for a run

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-knowledge` modules and process; `AgentTask`, `Agent`.
- **Roadmap phase:** 2
- **Depends on:** `store-artifacts`
