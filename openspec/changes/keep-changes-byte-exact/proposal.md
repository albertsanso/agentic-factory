# Proposal

## Why

A change over 5 MB, or with a text file that is not valid UTF-8 (such as a legacy file in ISO 8859-1), fails the run. Git emits such files as raw bytes, and every step after the sandbox handles the patch as a string.

## What Changes

- Carry changes as bytes from the sandbox to the next stage and to change delivery: collecting the diff, applying it in a sandbox, the REST contracts between processes, storage and the change digest.
- Replace the fixed 5 MB limit with a configured size.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `artifact-store`: change sets are kept byte for byte, up to a configured size (added by `store-artifacts`)

## Impact

- **Affected:** `SandboxService.changes` and `Processes` (stdout and stdin decoded as UTF-8), `CodeChange` and its digest, `RunChanges`, `imported_change.patch`, the change contracts in `asf-agent-execution-rest-api` and `asf-execution`, change delivery.
- **Roadmap phase:** 1
- **Depends on:** `store-artifacts`

## Open Questions

- How do the JSON contracts carry bytes: base64, or a separate binary endpoint?
- What is the default size limit?
