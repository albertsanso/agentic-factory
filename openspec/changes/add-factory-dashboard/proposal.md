# Proposal

## Why

Nobody can tell whether the factory delivers well or where work is stuck without asking for one work item at a time. Screen 01 of the [mockups](../../../docs/requirements/portal-screens.md) is the entry page that answers this.

## What Changes

- Show delivery, quality and cost figures for a period, compared with the period before.
- Show how much work is in each stage, and what waits for a person.
- List what needs the attention of the signed-in user.

## Capabilities

### New Capabilities

- `factory-reporting`: figures and overviews of the work across projects

### Modified Capabilities

None.

## Impact

- **Affected:** Read models in the control plane, fed by domain events; the web portal.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`, `set-up-projects`, `deliver-pull-requests`, `meter-model-usage`, `plan-iterations`
- **Boundary:** `add-observability` publishes metrics for monitoring tools. This change answers questions about work items, so its figures lead to them.

## Open Questions

- What counts as an escaped defect before `respond-to-incidents` exists: a rollback, a bug linked to a delivered work item, or both?
- Does lead time end with the merge or the deployment, for projects that the factory does not deploy?
- Who sets the target for cost per merged pull request, and per project or for all?
