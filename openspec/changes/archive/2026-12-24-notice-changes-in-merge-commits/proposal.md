# Proposal

## Why

The dashboard reports which pull requests people accepted without changes. A commit with several parents always counts as a merge of the base branch, so somebody who rewrites the code of the factory while they resolve a conflict still counts as having accepted it as it was.

## What Changes

- After a merge, compare each merge commit that a person made on the branch with the merge that Git makes of the same two commits.
- Count one that differs like any other commit of a person: the pull request is not accepted without changes, for the reason `COMMITS`.
- Keep counting a merge that only brings in the base branch as no change, also if it resolves a conflict and keeps the change of the factory.
- Leave it unknown if the comparison cannot be made.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `pull-request-follow-up`: what a merge commit of a person says about the change
- `factory-reporting`: the definition of acceptance without changes names merge commits

## Impact

- **Affected:** `asf-change-delivery` (core and the GitHub adapter), the README. No new table, endpoint, permission of the GitHub App, or DBOS workflow. The control plane needs Git 2.40 or later for the comparison.
- **Roadmap phase:** 3
- **Depends on:** `add-factory-dashboard`
- **Boundary:** who may approve does not change: the authors of the branch still include who only merged the base branch. Merges that were recorded before are not looked at again.
