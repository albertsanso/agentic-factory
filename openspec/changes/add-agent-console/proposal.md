# Proposal

## Why

`add-agent-registry`, `evaluate-agents` and `release-agents-gradually` decide which agent version does the work, but nobody can see that state or act on it (UC-10, UC-11). Screen 08 of the [mockups](../../../docs/requirements/portal-screens.md) shows the registry, the running canary and the scores behind it.

## What Changes

- Show every agent version in use, with model, tools, autonomy, score, cost per task and rollout state.
- Compare a canary with its baseline on real work, and show canaries among the things to act on in the dashboard.
- Create and publish a new version in the portal, without a pull request.
- Start evaluations, promote a version or roll it back from the portal.

## Capabilities

### New Capabilities

- `agent-administration`: creating and overseeing agent versions, and deciding on their release

### Modified Capabilities

None.

## Impact

- **Affected:** New endpoints in `asf-agent-execution-rest-api` and `asf-quality-rest-api`, the web portal. The other processes already take published versions from the registry, which the control plane fills from `config/agents/` at startup.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`, `evaluate-agents`, `release-agents-gradually`, `meter-model-usage`, `deliver-pull-requests`
- **Decided:** Publishing takes effect directly, as in `edit-workflow-definitions`. It makes a version available; work still reaches it only through evaluation and canary. This replaces the pull request that starts SD-6 in the overview.

## Open Questions

- May a version published in the portal get tools that no earlier version of its role had, or does that need a second person?
