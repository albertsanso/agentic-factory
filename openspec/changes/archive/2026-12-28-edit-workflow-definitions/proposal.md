# Proposal

## Why

With `configure-workflows`, changing a process means editing files by hand and restarting the control plane, and nobody sees the effect before it applies. The overview asks for a check against sample work before a version is published (UC-14), and the workflow editor (03 in the [mockups](../../../docs/requirements/portal-screens.md)) shows how people do it.

## What Changes

- Edit the stages, agents, exit criteria, gates and iteration rules of a workflow as a draft, starting from a published version, and see it as the text of a definition file.
- Check a draft before it is published: the rules for definition files, what the policy and the risk classes of chosen projects demand, every way that work can take through it, and what it would have meant for recent work.
- Publish it in the portal as a new version, without a file, a pull request or a restart, and move chosen projects to it in the same step, or when their iteration is closed.
- Ask for a security approver when a version has less control than the one it is based on.
- Retire a version that was published in the portal, so that no project can choose it any more.

## Capabilities

### New Capabilities

- `workflow-authoring`: drafting, checking, publishing and retiring workflow versions

### Modified Capabilities

- `workflow-definitions`: a version comes from a file or from a person in the portal, each with its own range of numbers
- `project-setup`: projects can choose versions from the portal, and a new version can wait for the end of an iteration
- `audit-trail`: publishing and retiring a workflow version are recorded with the name of the person

## Impact

- **Affected:** `asf-project-workflow` (drafts, checks, publishing, rest-api, one migration), `asf-orchestrator-core` (walking a definition), read-only lookups in the `api` of `asf-work-management`, `asf-governance` and `asf-agent-execution`, `asf-control-plane-runtime`, the web portal. No workflow step changes, and no other process.
- **Roadmap phase:** 3
- **Depends on:** `set-up-projects`, `evaluate-agents`, `add-web-portal`
- **Decided:** Publishing takes effect directly. The control plane stores published versions; the files in `config/workflows/` remain the source of the templates that ship with the factory. The checks, the recorded difference and the limit on who may publish take the place of a review.
- **Decided (2026-12-28):** The replay is computed from the definition and from what was recorded about recent work. It runs no agent and costs nothing, and it does not show how well agents do in the new process.
- **Decided (2026-12-28):** The person who publishes names the projects that move to the version. The default project follows the files only, so no edit changes work that nobody named.
- **Decided (2026-12-28):** Every operator may publish. A version with less control than its base needs an operator who also has the approver role `security`.

## Out of scope

- Running sample work with real agents. The factory would need a mode in which work passes all stages without delivery, budgets, figures and canaries.
- Workflows for reviews of pull requests, and portal versions for the workflows that settings name (`ASF_WORKFLOW`, `ASF_REVIEW_WORKFLOW`, `ASF_TESTS_WORKFLOW`).
- Signatures at gates, and the Regulated template: `sign-off-releases`.
- New agent roles, checks or artifact types, and a definition that inherits from another one (`extends` in the mockup). A draft is a copy.
- Moving work that has started to another version.
