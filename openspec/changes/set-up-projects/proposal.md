# Proposal

## Why

The factory has no notion of a project. All repositories share the same workflow, agents and limits, and adding one means editing files and restarting processes (UC-13, UC-14).

## What Changes

- Set up a project with repositories, approvers, budgets and a workflow template.
- Offer the Simple, Standard and Regulated templates, and custom ones based on them.
- Guide people through the setup in the portal, as in screen 02 of the [mockups](../../../docs/requirements/portal-screens.md).

## Capabilities

### New Capabilities

- `project-setup`: projects and their workflow templates

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-project-workflow` (core, persistence, rest-api), `config/workflows/`.
- **Roadmap phase:** 3
- **Depends on:** `configure-workflows`, `manage-policies-as-code`, `add-run-budgets`, `add-web-portal`
- **Boundary:** Editing the stages of a template belongs to `edit-workflow-definitions`.

## Open Questions

- How many stages and which signatures does the Regulated template have? Its card says 12 stages, all signed; the workflow editor shows 10, of which 3 are signed.
- Can a repository belong to more than one project?
