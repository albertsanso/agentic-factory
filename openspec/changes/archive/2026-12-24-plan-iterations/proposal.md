# Proposal

## Why

Intents are independent of each other. There are no requirements, priorities, iterations or reports on what was delivered (UC-15, UC-16).

## What Changes

- Manage versioned requirements of a project and a backlog in the order of their priority.
- Start the work of a requirement from the requirement: the factory creates its work items, and their specifications keep its acceptance criteria.
- Plan, run and close iterations, with a scope that the factory proposes with reasons and people adjust.
- Control changes to the scope of a running iteration.
- Trace each requirement to its work items, pull requests and the tests that cover its criteria, and derive its status from them.
- Let a project choose how it iterates, as a step of its setup, and change its workflow version only between iterations.
- Let a workflow definition require iterations and name who approves their scope. Ship `standard@1.1.0`, whose scope a product owner approves.
- Show backlog, scope, capacity and report in the portal, as in screen 04 of the [mockups](../../../docs/requirements/portal-screens.md).

## Capabilities

### New Capabilities

- `requirements-management`: versioned requirements and their coverage
- `iteration-planning`: planning, running and closing iterations

### Modified Capabilities

- `project-setup`: the iterations of a project
- `workflow-definitions`: definitions that require iterations and name who approves their scope
- `intent-intake`: urgent work outside an iteration
- `intent-specification`: specifications that keep the criteria of a requirement
- `audit-trail`: what people do with requirements and iterations
- `web-portal`: the pages of requirements and iterations

## Impact

- **Affected:** `asf-work-management` (requirement, iteration), `asf-project-workflow` (settings of a project, definitions), `asf-agent-execution` (a run that proposes a scope), a new agent role `iteration-planner`, `config/workflows`, the web portal. No new DBOS workflow, and the steps of the existing ones stay.
- **Roadmap phase:** 3
- **Depends on:** `set-up-projects`, `specify-intents`, `run-tasks-in-parallel` (Planner), `add-web-portal`
- **Boundary:** Deployments and signed approvals belong to `sign-off-releases`, which also ships the Regulated template. Issues of an external tracker belong to `sync-issue-trackers`.

## Decided

- **Review time is estimated, not measured.** A project says how many minutes of review a work item needs. The factory sees how long a gate waited and not how long somebody read, so the report shows the waiting time next to the estimate and calls it that.
- **Urgent work runs outside the iteration.** Where the workflow requires iterations, an intent needs a reason why it cannot wait. It keeps every gate and check, and the report lists it with its cost.
