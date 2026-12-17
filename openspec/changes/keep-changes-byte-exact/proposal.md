# Proposal

## Why

A change over 5 MB, or with a text file that is not valid UTF-8 (such as a legacy file in ISO 8859-1), fails the run. Git emits such files as raw bytes, and every step after the sandbox handles the patch as a string. Importing the branch of a pull request (`GitWorkspace`) already corrupts such a file that a person committed: it decodes the diff as UTF-8 without checking it, and its 5 MB limit counts characters, not bytes.

## What Changes

- Carry changes as bytes from the sandbox to the next stage and to change delivery: collecting the diff, applying it in a sandbox, importing a pull request's branch, storage and the change digest.
- Bytes travel only on the steps that need them, as `application/octet-stream`, never as base64: control plane to tool gateway, tool gateway to execution, and execution's `/changes` back to the control plane.
- Replace the fixed 5 MB limit with a configured size.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `artifact-store`: change sets are kept byte for byte, up to a configured size (added by `store-artifacts`)

## Impact

- **Affected:** `SandboxService.changes` and `Processes` (stdout and stdin decoded as UTF-8), `Changes`, `ChangeSet`, `CodeChange`, `RunChanges`, `ImportedChange`, `run.patch` and `imported_change.patch` (`text` to `bytea`), the tool gateway's `Workspace`, the change endpoints of the control plane and of execution, `GitWorkspace` in change delivery.
- `CodeChange.digest()` keeps its values: for a valid UTF-8 patch, hashing the raw bytes gives the same result, so stored digests need no migration.
- **Roadmap phase:** 1
- **Depends on:** `store-artifacts`

## Open Questions

- What is the default size limit?
