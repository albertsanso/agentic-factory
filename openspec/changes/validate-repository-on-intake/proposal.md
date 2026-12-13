# Proposal

## Why

The control plane accepts any `repository` name in an intent. A typo is only discovered when the Coder uses its first tool, so the requester hears about it late and after paid model calls.

## What Changes

- Reject an intent for a repository that is not configured, at submission.
- Give requesters a way to see which repositories they can name.

## Capabilities

### New Capabilities

- `intent-intake`: what an intent must contain to be accepted

### Modified Capabilities

None.

## Impact

- **Affected:** `WorkItemController`, `SandboxApi` and its client, `config/repositories.yaml`.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Should intake be refused while the execution process is unreachable, or accepted and checked later?
