# Proposal

## Why

Intents are independent of each other. There are no requirements, priorities, iterations or reports on what was delivered (UC-15, UC-16).

## What Changes

- Manage versioned requirements and a backlog.
- Plan, run and close iterations, with a scope that the Planner proposes and people adjust.
- Control changes to the scope of a running iteration.
- Trace requirements to tests and deployments, by linking each specification of `specify-intents` to the requirement that it implements.
- Let a project choose how it iterates, as a step of its setup, and change its template only between iterations.
- Show backlog, scope, capacity and report in the portal, as in screen 04 of the [mockups](../../../docs/requirements/portal-screens.md).

## Capabilities

### New Capabilities

- `requirements-management`: versioned requirements and their coverage
- `iteration-planning`: planning, running and closing iterations

### Modified Capabilities

- `project-setup`: the iterations of a project

## Impact

- **Affected:** `asf-work-management-core` (requirement, iteration), new iteration workflow.
- **Roadmap phase:** 3
- **Depends on:** `set-up-projects`, `specify-intents`, `run-tasks-in-parallel` (Planner), `add-web-portal`

## Open Questions

- How is the review time of people estimated and measured?
- Does urgent work, such as a hotfix, run outside the iteration when iterations are mandatory?
