# Proposal

## Why

With `configure-workflows`, changing a process means editing files by hand, and nobody sees the effect before it applies. The overview asks for a check against sample work before a version is published (UC-14), and the workflow editor (03 in the [mockups](../../../docs/requirements/portal-screens.md)) shows how people do it.

## What Changes

- Edit the stages, agents, exit criteria and gates of a workflow as a draft.
- Check a draft: schema, mandatory gates, and a replay of sample work items.
- Publish a draft from the portal as a new version for new work, effective at once and without a pull request.

## Capabilities

### New Capabilities

- `workflow-authoring`: drafting, checking and publishing workflow versions

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-project-workflow` (drafts, checks, rest-api), replay in `asf-quality` and `asf-orchestrator-dbos`, the web portal.
- **Roadmap phase:** 3
- **Depends on:** `set-up-projects`, `evaluate-agents`, `add-web-portal`
- **Decided:** Publishing takes effect directly. The control plane stores published versions; the files in `config/workflows/` remain the source of the templates that ship with the factory. The checks, the recorded difference and the limit on who may publish take the place of a review.

## Open Questions

- Which work items serve as samples for a new project that has none?
