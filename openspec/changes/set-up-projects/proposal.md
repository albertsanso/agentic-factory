# Proposal

## Why

The factory has no notion of a project. All repositories share the same workflow, agents and limits, and adding one means editing files and restarting processes (UC-13, UC-14).

## What Changes

- Set up a project with repositories, approvers, budgets and a workflow template.
- Offer the Simple, Standard and Regulated templates, and custom ones based on them.

## Capabilities

### New Capabilities

- `project-setup`: projects and their workflow templates

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-project-workflow` (core, persistence, rest-api), `config/workflows/`.
- **Roadmap phase:** 3
- **Depends on:** `configure-workflows`, `manage-policies-as-code`
