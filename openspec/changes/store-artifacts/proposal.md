# Proposal

## Why

Stages exchange free text and a patch in the run table. Reports follow no schema, so later stages and agents cannot rely on their structure, and a second round of a stage overwrites what the first produced. Every tool call also fetches the run grant with the whole patch, though only the first call, which opens the sandbox, needs it.

## What Changes

- Store versioned artifacts: plans, reports and change sets.
- Validate each type against a schema.
- Run grants name their starting change set instead of carrying it. The tool gateway fetches its content from the control plane once, when it opens the sandbox.
- Change sets keep today's limits: at most 5 MB and valid UTF-8. `keep-changes-byte-exact` removes them.

## Capabilities

### New Capabilities

- `artifact-store`: typed, versioned outputs of agent runs

### Modified Capabilities

None.

## Impact

- **Affected:** `CodeChange`, `StageOutput`, `StageResults`, `RunChanges`, `StageReport`; the readers of `StageResults` in governance (`Evidence`, `RiskAssessor`, `OpenGateCommandHandler`) and change delivery (`PullRequestDescription`, `DeliverChangeCommandHandler`, `CheckPullRequestCommandHandler`); `RunGrant`, `TokenGrant` and `FindTokenGrantQueryHandler`; the tool gateway's `Workspace` and `McpEndpoint`; a new control-plane endpoint for the content of a change set, with a rule in `SecurityConfiguration` for the tool gateway only; new `asf-knowledge` modules (artifact).
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Object storage from the start, or PostgreSQL until phase 2?
- When an agent cannot repair a report that breaks its schema, does the run fail or is the work item blocked?
