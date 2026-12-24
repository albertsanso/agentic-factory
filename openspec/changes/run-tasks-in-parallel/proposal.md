# Proposal

## Why

A work item is one task for one Coder. Larger work does not fit into one agent run and its budget, and nothing can run side by side, so it takes as long as all its parts together.

## What Changes

- Add a Planner that splits an approved specification into tasks with dependencies.
- Run independent tasks at the same time, each in its own sandbox, and merge each finished one into the change of the work item. An agent resolves conflicts.
- Test and review the combined change as a whole, as today. Defects return to one Coder, who works on the combined change.
- Keep finished tasks when another one is blocked: a retry or an answer runs only what is left.
- Ship this as a workflow of its own, `planned@1.0.0`, which a project or an installation chooses. Work on every other workflow does not change.
- Show the tasks of a work item in the API and the portal.

## Capabilities

### New Capabilities

- `task-planning`: splitting work into tasks, running them in parallel and combining their changes

### Modified Capabilities

- `workflow-definitions`: a stage can run the tasks of a plan
- `work-item-recovery`: retry, answer, pause and cancel for work with tasks
- `run-budgets`: several runs of a work item can spend at the same time
- `audit-trail`: plans, and the task of each run, are recorded
- `web-portal`: the tasks of a work item

## Impact

- **Affected:** `asf-work-management` (new aggregate), `asf-agent-execution` (plans, task runs, merges), `asf-orchestrator`, `asf-execution` (merge in a sandbox), `asf-tool-gateway` (start of a sandbox), `asf-project-workflow`, `asf-governance` (provenance), the web portal, `config/agents/planner/`, `config/artifact-types/plan/`, `config/workflows/`.
- **Roadmap phase:** 3
- **Depends on:** `specify-intents`, `configure-workflows`
- **Boundary:** Estimates and the scope of an iteration belong to `plan-iterations`, which extends the Planner.
- **Boundary:** One work item still ends in one pull request. A series of pull requests belongs to `modernise-legacy-code`.

## Decided

- Nobody approves a plan. The requester approved the specification, and people approve the combined change.
- After the tasks, nothing returns to the Planner: rework and feedback go to one Coder.
