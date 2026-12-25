# Proposal

## Why

The factory registers, evaluates, tries and releases agent versions, but only over the API: nobody sees which versions do the work and how well, and a new version needs a file and a restart (UC-10, UC-11). Screen 08 of the [mockups](../../../docs/requirements/portal-screens.md) shows the registry, the running canary and the scores behind it.

## What Changes

- Show every agent version in use, with model, tools, whether its changes are kept, score, cost per work item and state.
- Compare a canary with the version it would replace on real work, and show canaries that need a decision in the dashboard.
- Create and publish a new version in the portal, without a pull request or a restart.
- Let a second person approve a version that gets more tools than any before it.
- Start evaluations and canaries, release, withdraw and go back from the portal.

## Capabilities

### New Capabilities

- `agent-administration`: creating and overseeing agent versions, and deciding on their release

### Modified Capabilities

- `agent-registry`: a version comes from a folder or from a person in the portal
- `factory-reporting`: canaries and versions that wait for an operator are among the pending decisions
- `audit-trail`: publishing, approving and declining a version are recorded with the name of the person

## Impact

- **Affected:** `asf-agent-execution` (publishing, approval, figures by version, new endpoints), `asf-work-management` and `asf-governance` (how given work items ended, and their rework rounds), `asf-quality` (scores; refuses to evaluate a version that waits for approval), `asf-control-plane-runtime`, the web portal. The other processes take published versions from the control plane already.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`, `evaluate-agents`, `release-agents-gradually`, `meter-model-usage`, `deliver-pull-requests`
- **Decided:** Publishing takes effect directly, as in `edit-workflow-definitions`. It makes a version available; work still reaches it only through a release or a canary, under their existing rules. This replaces the pull request that starts SD-6 in the overview.
- **Decided:** A version that has more tools than every earlier version of its role runs nowhere, not even in an evaluation, until another operator approved it. Folders are not affected: a review of the files stands for the second person.
- **Decided:** The portal cannot change what a role is: the type of its report, whether its changes are kept, and its argument rules come from the version that the new one is based on. Changing them, and a new role, needs a folder.
- **Decided:** "Autonomy" in the mockup is no setting of an agent. The console shows whether its changes are kept or only its report.
