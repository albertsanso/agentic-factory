# Proposal

## Why

`deliver-pull-requests` ends when the pull request opens. After that, the factory does not see red builds, review comments, conflicts with a moved base branch, or commits that people push to the branch.

## What Changes

- Receive CI results and review comments from GitHub through webhooks, and return failed checks and requested changes to the Coder within the limit for rework rounds.
- Bring a change up to date when the base branch has moved and it no longer applies, and verify it again.
- Refuse the approval of a gate by an author of a commit in the change. `add-risk-gates` refuses only the requester, because until people push to the branch, only agents author changes.
- Record when a pull request is merged or closed.

## Capabilities

### New Capabilities

- `pull-request-follow-up`: reacting to what happens to a pull request after it opens

### Modified Capabilities

None. The rule on authors of commits is in `pull-request-follow-up` until this change is planned in detail.

## Impact

- **Affected:** `asf-change-delivery-rest-api` (webhooks with a secret), `asf-change-delivery-core`, the workflow interpreter, `asf-governance-core`
- **Roadmap phase:** 2
- **Depends on:** `deliver-pull-requests`

## Open Questions

- Does a work item stay open until its pull request is merged or closed, or does it reopen when feedback arrives?
