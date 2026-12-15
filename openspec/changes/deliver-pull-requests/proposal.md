# Proposal

## Why

The factory ends with a patch that a person has to download and apply. It never pushes a branch, opens a pull request or looks at CI.

## What Changes

- Push the changes to a branch and open a pull request.
- Follow CI results and review comments, and react to them.
- Use short-lived credentials that never enter a sandbox.
- Refuse the approval of a gate by an author of a commit in the change. `add-risk-gates` refuses the requester only, as until this change only agents author changes.

## Capabilities

### New Capabilities

- `change-delivery`: turning collected changes into pull requests

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-change-delivery` modules with a GitHub adapter; `ChangesController`.
- **Roadmap phase:** 2
- **Depends on:** `add-risk-gates`, `authenticate-services`

## Open Questions

- Is GitHub the first platform, as the structure proposal assumes?
