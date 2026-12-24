# Proposal

## Why

Nobody can tell whether the factory delivers well or where work is stuck without opening one work item at a time. Screen 01 of the [mockups](../../../docs/requirements/portal-screens.md) is the entry page that answers this.

## What Changes

- Show lead time, the share of pull requests accepted without changes, and cost per merged pull request, for a period and compared with the period before.
- List the work items behind each figure.
- Show how much open work is in each stage, and whether it runs, waits for a person, is blocked or is paused.
- List what the signed-in user can act on: gates, scopes of iterations and blocked work.
- Show how far each active iteration is.
- Make this the first page of the portal.
- Notice commits that people push to a pull request right before they merge it, which the factory does not record today.

## Capabilities

### New Capabilities

- `factory-reporting`: figures and overviews of the work across projects

### Modified Capabilities

- `web-portal`: the dashboard as the first page
- `pull-request-follow-up`: whether people changed what they merged

## Impact

- **Affected:** `asf-work-management` (overview, figures, filters of the list), `asf-governance` (times from the journal), `asf-change-delivery` (how a pull request ended), the web portal. No new module, process or DBOS workflow.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`, `set-up-projects`, `deliver-pull-requests`, `meter-model-usage`, `plan-iterations`
- **Boundary:** `add-observability` publishes metrics for monitoring tools. This change answers questions about work items, so its figures lead to them. Canaries among the things to act on belong to `release-agents-gradually`, campaigns to `run-maintenance-campaigns`.

## Decided

- **Escaped defects are left out.** Nothing records a rollback or links a bug to delivered work. The figure comes with `respond-to-incidents`.
- **Lead time ends with the merge**, or with the end of the work in a repository without pull requests, and is labelled so. `sign-off-releases` can add the time to the deployment.
- **Cost has no target yet.** It is compared with the period before. Real figures should show first what target makes sense.
