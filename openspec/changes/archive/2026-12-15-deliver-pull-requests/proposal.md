# Proposal

## Why

The factory ends with a patch that a person has to download and apply. It never pushes a branch or opens a pull request, so the agents' work does not enter the team's normal review.

## What Changes

- When the last stage and its gate have passed, push the approved change to a branch of the work item and open one pull request on GitHub. The work item is done once the pull request is open.
- Describe the work in the pull request: intent, risk tier, gate decisions and the reports of the agents.
- Use GitHub App installation tokens: one repository, at most one hour, only in the control plane, never in a sandbox, prompt or log.
- Block the work item when delivery fails for good; let people retry or cancel it.
- Repositories without `github` in `config/repositories.yaml` keep ending with the patch.

Out of scope, moved to `follow-pull-requests`:
- following CI results and review comments;
- bringing conflicting changes up to date;
- refusing gate approvals by authors of commits.

Nothing merges.

## Capabilities

### New Capabilities

- `change-delivery`: turning approved changes into pull requests

### Modified Capabilities

- `work-item-recovery`: work in delivery can be cancelled and retried, but not paused or answered

## Impact

- **Affected:**
  - New modules `asf-change-delivery-api`, `-core`, `-persistence`, `-adapter-api`, `-rest-api` and `-adapter-github`, hosted by the control plane, with the schema `change_delivery`.
  - `WorkItem` gets the status `DELIVERING`.
  - `DeliveryWorkflow` gets the workflows `delivered` and `deliveryFailed`, and `dbos.application.version` becomes `"5"`.
  - `asf-governance-api` gets the read-only `GateRecords`.
  - `config/repositories.yaml` gets `github` and `base`, and the control plane reads it too.
  - `ChangesController` no longer calls the patch the final result.
  - The end-to-end tests get a fake GitHub.
- **Roadmap phase:** 2
- **Depends on:** `add-risk-gates`, `authenticate-services`
